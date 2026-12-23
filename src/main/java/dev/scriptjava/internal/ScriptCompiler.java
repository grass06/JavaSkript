package dev.scriptjava.internal;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;

/** Compiles scripts in memory with the compiler that comes with the JDK the server runs on. */
public final class ScriptCompiler implements AutoCloseable {
	private static final List<String> OPTIONS = List.of("-g", "-proc:none", "-nowarn", "-Xlint:none");

	private final JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
	/** Shared by all compiles, so that the jars are only opened once. */
	private final StandardJavaFileManager files;

	public ScriptCompiler(List<Path> classpath) {
		files = javac.getStandardFileManager(null, Locale.ENGLISH, StandardCharsets.UTF_8);
		try {
			files.setLocationFromPaths(StandardLocation.CLASS_PATH, classpath);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Whether this Java has a compiler: a JDK does, a JRE doesn't. */
	public static boolean available() {
		return ToolProvider.getSystemJavaCompiler() != null;
	}

	/**
	 * Compiles files that belong together.
	 *
	 * @param files their text, by the path without ".java", like "games/Parkour"
	 * @param library compiled classes they can use, by name
	 */
	public synchronized CompileResult compile(Map<String, String> files, Map<String, CompiledClass> library) {
		DiagnosticCollector<JavaFileObject> problems = new DiagnosticCollector<>();
		ClassFiles classes = new ClassFiles(this.files, library);
		Set<String> own = new HashSet<>(library.keySet());
		files.forEach((name, text) -> {
			if (!ScriptSource.hasPackage(text)) own.add(name.substring(name.lastIndexOf('/') + 1));
		});
		List<SourceText> sources = files.entrySet().stream()
				.map(file -> new SourceText(ScriptSource.of(file.getKey(), file.getValue(), own)))
				.toList();
		String fileNames = sources.stream().map(text -> text.source.fileName()).collect(Collectors.joining(", "));
		boolean compiled = javac.getTask(null, classes, problems, OPTIONS, null, sources).call();
		if (compiled) return new CompileResult(classes.written(), List.of(), classes.usedLibrary);
		List<CompileError> errors = problems.getDiagnostics().stream()
				.filter(problem -> problem.getKind() == Diagnostic.Kind.ERROR)
				.map(problem -> toError(problem, fileNames))
				.toList();
		// A crash isn't in the list of problems. The compiler writes those to the console itself.
		if (errors.isEmpty()) errors = List.of(new CompileError(fileNames, "the compiler crashed on this. The console says why."));
		return new CompileResult(Map.of(), errors, classes.usedLibrary);
	}

	@Override
	public synchronized void close() {
		try {
			files.close();
		} catch (IOException ignored) {
			// It only lets go of the opened jars.
		}
	}

	/** @param fileNames for a problem that isn't about one of the files */
	private static CompileError toError(Diagnostic<? extends JavaFileObject> problem, String fileNames) {
		String message = CompilerMessage.shorten(problem.getMessage(Locale.ENGLISH));
		if (!(problem.getSource() instanceof SourceText file)) return new CompileError(fileNames, message);
		ScriptSource source = file.source;
		if (problem.getPosition() == Diagnostic.NOPOS) return new CompileError(source.fileName(), message);
		int line = (int) problem.getLineNumber();
		return new CompileError(source.fileName(), line, source.columnAt((int) problem.getPosition()), message, source.line(line));
	}

	/** An address the compiler takes. Folders can have spaces in their name, so they need the constructor that escapes them. */
	private static URI address(String path) {
		try {
			return new URI("script", null, "/" + path, null);
		} catch (URISyntaxException e) {
			throw new IllegalArgumentException(e);
		}
	}

	private static final class SourceText extends SimpleJavaFileObject {
		private final ScriptSource source;

		SourceText(ScriptSource source) {
			super(address(source.fileName()), Kind.SOURCE);
			this.source = source;
		}

		@Override
		public CharSequence getCharContent(boolean ignoreEncodingErrors) {
			return source.compiledText();
		}
	}

	/** A class that the compiler makes. */
	private static final class ClassBytes extends SimpleJavaFileObject {
		private final String file;
		private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

		ClassBytes(String className, String file) {
			super(address(className.replace('.', '/') + ".class"), Kind.CLASS);
			this.file = file;
		}

		@Override
		public OutputStream openOutputStream() {
			return bytes;
		}
	}

	/** Keeps the compiled classes in memory, and shows the compiler the ones of the library. */
	private static final class ClassFiles extends ForwardingJavaFileManager<StandardJavaFileManager> {
		private final Map<String, ClassBytes> written = new HashMap<>();
		private final Map<String, CompiledClass> library;
		private boolean usedLibrary;

		ClassFiles(StandardJavaFileManager files, Map<String, CompiledClass> library) {
			super(files);
			this.library = library;
		}

		/** One of the library. The compiler only opens the ones it needs. */
		private final class LibraryClass extends SimpleJavaFileObject {
			private final String name;

			LibraryClass(String name) {
				super(address(name.replace('.', '/') + ".class"), Kind.CLASS);
				this.name = name;
			}

			@Override
			public InputStream openInputStream() {
				usedLibrary = true;
				return new ByteArrayInputStream(library.get(name).bytes());
			}
		}

		@Override
		public Iterable<JavaFileObject> list(JavaFileManager.Location location, String packageName,
				Set<JavaFileObject.Kind> kinds, boolean recurse) throws IOException {
			Iterable<JavaFileObject> others = super.list(location, packageName, kinds, recurse);
			if (location != StandardLocation.CLASS_PATH || !kinds.contains(JavaFileObject.Kind.CLASS)) return others;
			List<JavaFileObject> all = new ArrayList<>();
			for (String name : library.keySet()) {
				if (name.substring(0, Math.max(0, name.lastIndexOf('.'))).equals(packageName)) all.add(new LibraryClass(name));
			}
			others.forEach(all::add);
			return all;
		}

		@Override
		public String inferBinaryName(JavaFileManager.Location location, JavaFileObject file) {
			return file instanceof LibraryClass type ? type.name : super.inferBinaryName(location, file);
		}

		@Override
		public JavaFileObject getJavaFileForOutput(JavaFileManager.Location location, String className,
				JavaFileObject.Kind kind, FileObject sibling) {
			ClassBytes type = new ClassBytes(className, ((SourceText) sibling).source.fileName());
			written.put(className, type);
			return type;
		}

		Map<String, CompiledClass> written() {
			return written.entrySet().stream().collect(Collectors.toUnmodifiableMap(Map.Entry::getKey,
					type -> new CompiledClass(type.getValue().file, type.getValue().bytes.toByteArray())));
		}
	}
}
