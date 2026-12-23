package dev.scriptjava.internal;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
	private static final CompileError CRASH =
			new CompileError(0, 0, "the compiler crashed on this script. The console says why.", "");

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

	public synchronized CompileResult compile(ScriptSource source) {
		DiagnosticCollector<JavaFileObject> problems = new DiagnosticCollector<>();
		ClassCollector output = new ClassCollector(files);
		boolean compiled = javac.getTask(null, output, problems, OPTIONS, null, List.of(new SourceText(source))).call();
		List<CompileError> errors = problems.getDiagnostics().stream()
				.filter(problem -> problem.getKind() == Diagnostic.Kind.ERROR)
				.map(problem -> toError(problem, source))
				.toList();
		if (compiled) return new CompileResult(output.classes(), List.of());
		// A crash isn't in the list of problems. The compiler writes those to the console itself.
		if (errors.isEmpty()) errors = List.of(CRASH);
		return new CompileResult(Map.of(), errors);
	}

	@Override
	public synchronized void close() {
		try {
			files.close();
		} catch (IOException ignored) {
			// It only lets go of the opened jars.
		}
	}

	private static CompileError toError(Diagnostic<?> problem, ScriptSource source) {
		String message = CompilerMessage.shorten(problem.getMessage(Locale.ENGLISH));
		if (problem.getPosition() == Diagnostic.NOPOS) return new CompileError(0, 0, message, "");
		int line = (int) problem.getLineNumber();
		return new CompileError(line, source.columnAt((int) problem.getPosition()), message, source.line(line));
	}

	private static final class SourceText extends SimpleJavaFileObject {
		private final String text;

		SourceText(ScriptSource source) {
			super(URI.create("script:///" + source.fileName()), Kind.SOURCE);
			text = source.compiledText();
		}

		@Override
		public CharSequence getCharContent(boolean ignoreEncodingErrors) {
			return text;
		}
	}

	private static final class ClassBytes extends SimpleJavaFileObject {
		private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

		ClassBytes(String className) {
			super(URI.create("script:///" + className.replace('.', '/') + ".class"), Kind.CLASS);
		}

		@Override
		public OutputStream openOutputStream() {
			return bytes;
		}
	}

	private static final class ClassCollector extends ForwardingJavaFileManager<StandardJavaFileManager> {
		private final Map<String, ClassBytes> written = new HashMap<>();

		ClassCollector(StandardJavaFileManager files) {
			super(files);
		}

		@Override
		public JavaFileObject getJavaFileForOutput(JavaFileManager.Location location, String className,
				JavaFileObject.Kind kind, FileObject sibling) {
			ClassBytes file = new ClassBytes(className);
			written.put(className, file);
			return file;
		}

		Map<String, byte[]> classes() {
			Map<String, byte[]> classes = new HashMap<>();
			written.forEach((name, file) -> classes.put(name, file.bytes.toByteArray()));
			return Map.copyOf(classes);
		}
	}
}
