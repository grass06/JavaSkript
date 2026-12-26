package dev.scriptjava;

import dev.scriptjava.SourceFolder.Stamp;
import dev.scriptjava.internal.CompileError;
import dev.scriptjava.internal.CompileResult;
import dev.scriptjava.internal.CompiledClass;
import dev.scriptjava.internal.ScriptClassLoader;
import dev.scriptjava.internal.ScriptCompiler;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.lang.model.SourceVersion;

/** Compiles scripts and the code they share. It works on any thread, and never throws. */
final class ScriptBuilder {
	/** What the names of shared files start with in messages. */
	static final String SHARED = "shared/";
	private static final Pattern UNKNOWN_CLASS = Pattern.compile("cannot find symbol: (?:class|variable) (\\w+)");

	/**
	 * The files in the shared folder, compiled. Every script that uses them gets the same classes, and with that also
	 * what those remember.
	 *
	 * @param files their text by name
	 * @param loader null when there are no files
	 */
	record Shared(Map<String, String> files, Map<String, CompiledClass> classes, ScriptClassLoader loader) {
		static final Shared NOTHING = new Shared(Map.of(), Map.of(), null);
	}

	/**
	 * A compiled script. It's kept while it runs, to go back to when the next version doesn't load.
	 *
	 * @param parent has the other classes it needs. An old version keeps its own, because it may not fit newer shared code
	 */
	record Version(Map<String, CompiledClass> classes, String mainClass, ClassLoader parent) {
		boolean usesShared() {
			return parent instanceof ScriptClassLoader;
		}

		ScriptClassLoader newLoader() {
			return new ScriptClassLoader(classes, parent);
		}
	}

	/** What came out of compiling a script: a version, or errors. */
	record Build(String name, Version version, List<CompileError> errors) {}

	/**
	 * What came out of a reload.
	 *
	 * @param shared for from now on. It's still the old one when nothing changed, or when there are errors
	 */
	record Builds(Shared shared, List<CompileError> sharedErrors, List<Build> scripts) {}

	private final SourceFolder scripts;
	private final SourceFolder sharedFiles;
	private final ScriptCompiler compiler;
	private final Platform platform;
	private final ClassLoader server;
	private final Libraries libraries;
	private Map<Path, Stamp> usedLibraries = Map.of();
	/** The server, the plugins and the libraries. */
	private volatile ClassLoader parent;

	/** @param server where scripts find the classes of the server and of plugins */
	ScriptBuilder(SourceFolder scripts, SourceFolder sharedFiles, ScriptCompiler compiler, Platform platform, ClassLoader server,
			Libraries libraries) {
		this.scripts = scripts;
		this.sharedFiles = sharedFiles;
		this.compiler = compiler;
		this.platform = platform;
		this.server = server;
		this.libraries = libraries;
		parent = server;
	}

	/**
	 * @param old the shared code that's in use
	 * @param startOver whether it has to forget what it remembers, also when its files didn't change
	 * @param newLibraries whether to look for new libraries. Only when all scripts are compiled
	 * @param files the scripts to compile
	 * @param needShared the ones to compile too when there's new shared code
	 */
	Builds build(Shared old, boolean startOver, boolean newLibraries, List<ScriptFile> files, List<ScriptFile> needShared) {
		if (newLibraries) findLibraries();
		List<CompileError> errors = new ArrayList<>();
		Shared shared = buildShared(old, startOver, errors);
		Stream<ScriptFile> all = shared == old ? files.stream()
				: Stream.concat(files.stream(), needShared.stream()).distinct().sorted(ScriptFile.BY_NAME);
		return new Builds(shared, errors, all.map(file -> build(file, shared)).toList());
	}

	/** Scripts that keep running with their old version keep the old ones too. */
	private void findLibraries() {
		try {
			Map<Path, Stamp> found = libraries.find();
			if (found.equals(usedLibraries)) return;
			compiler.useAlso(found.keySet());
			URL[] jars = new URL[found.size()];
			int i = 0;
			for (Path jar : found.keySet()) jars[i++] = jar.toUri().toURL();
			parent = found.isEmpty() ? server : new URLClassLoader("libraries", jars, server);
			usedLibraries = found;
			List<String> names = found.keySet().stream().map(jar -> jar.getFileName().toString()).toList();
			if (!names.isEmpty()) platform.log(Level.INFO, "Scripts can use " + Plural.list(names, "and") + ".", null);
		} catch (Throwable e) {
			platform.log(Level.SEVERE, "Can't use the libraries for scripts", e);
		}
	}

	private Shared buildShared(Shared old, boolean startOver, List<CompileError> errors) {
		try {
			Map<String, String> files = new LinkedHashMap<>();
			for (ScriptFile file : sharedFiles.enabledFiles()) {
				String name = SHARED + file.name();
				try {
					files.put(name, sharedFiles.read(file));
				} catch (Throwable e) {
					errors.add(explain(name + ScriptFile.EXTENSION, e));
				}
			}
			if (!errors.isEmpty() || files.equals(old.files()) && (files.isEmpty() || !startOver)) return old;
			if (files.isEmpty()) return Shared.NOTHING;

			CompileResult result = compiler.compile(files, Map.of());
			errors.addAll(withHints(result.errors()));
			if (!result.ok()) return old;
			ScriptClassLoader loader = ScriptClassLoader.shared(result.classes(), parent);
			for (String script : scriptClasses(loader)) {
				errors.add(new CompileError(loader.fileOf(script), "this is a script, so it has to be in the scripts folder."
						+ " A class that scripts extend has to be abstract."));
			}
			return errors.isEmpty() ? new Shared(files, result.classes(), loader) : old;
		} catch (Throwable e) {
			errors.add(explain("The shared code", e));
			return old;
		}
	}

	private Build build(ScriptFile file, Shared shared) {
		String name = file.name();
		try {
			String text = scripts.read(file);
			if (!SourceVersion.isIdentifier(file.shortName()) || SourceVersion.isKeyword(file.shortName())) {
				return failed(name, "a Java class can't have this name. Name the file after its class, like MyScript.java.");
			}
			return build(name, text, shared);
		} catch (Throwable e) {
			return new Build(name, null, List.of(explain(name + ScriptFile.EXTENSION, e)));
		}
	}

	/** Compiles one script that uses the shared code. */
	Build build(String name, String text, Shared shared) {
		try {
			CompileResult result = compiler.compile(Map.of(name, text), shared.classes());
			if (!result.ok()) return new Build(name, null, withHints(result.errors()));
			ClassLoader others = result.usesLibrary() ? shared.loader() : parent;
			List<String> main = scriptClasses(new ScriptClassLoader(result.classes(), others));
			if (main.isEmpty()) return failed(name, "it has no class that extends Script.");
			if (main.size() > 1) {
				return failed(name, "it has more than one class that extends Script: " + String.join(", ", main) + ".");
			}
			return new Build(name, new Version(result.classes(), main.getFirst(), others), List.of());
		} catch (Throwable e) {
			return new Build(name, null, List.of(explain(name + ScriptFile.EXTENSION, e)));
		}
	}

	private static Build failed(String name, String reason) {
		return new Build(name, null, List.of(new CompileError(name + ScriptFile.EXTENSION, reason)));
	}

	/** Whatever it is, the reload has to finish: otherwise nothing could be reloaded anymore. */
	private CompileError explain(String fileName, Throwable error) {
		if (error instanceof CharacterCodingException) return new CompileError(fileName, "it isn't saved as UTF-8 text.");
		platform.log(Level.SEVERE, "Couldn't compile " + fileName, error);
		return new CompileError(fileName, "it can't be compiled: " + error);
	}

	private static List<String> scriptClasses(ScriptClassLoader loader) throws ClassNotFoundException {
		return loader.topLevelClasses().stream()
				.filter(type -> Script.class.isAssignableFrom(type) && !Modifier.isAbstract(type.getModifiers()))
				.map(Class::getName)
				.toList();
	}

	/** When someone uses a script from another file, the compiler only says that it can't find it. */
	private List<CompileError> withHints(List<CompileError> errors) {
		List<String> others = errors.isEmpty() ? List.of() : scripts.files().stream().map(ScriptFile::shortName).toList();
		return errors.stream().map(error -> {
			Matcher unknown = UNKNOWN_CLASS.matcher(error.message());
			if (!unknown.matches() || !others.contains(unknown.group(1))) return error;
			return new CompileError(error.file(), error.line(), error.column(), error.message()
					+ ". That's a script, and other code can only use what's in the shared folder.", error.sourceLine());
		}).toList();
	}
}
