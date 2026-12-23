package dev.scriptjava;

import dev.scriptjava.internal.CompileError;
import dev.scriptjava.internal.CompileResult;
import dev.scriptjava.internal.ScriptClassLoader;
import dev.scriptjava.internal.ScriptCompiler;
import dev.scriptjava.internal.ScriptSource;
import dev.scriptjava.internal.StackLines;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Modifier;
import java.nio.charset.CharacterCodingException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.lang.model.SourceVersion;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;

/**
 * Knows which scripts there are and which ones run, and swaps them while the server is on. Use it from the main thread.
 * Compiling a reload happens on another one.
 */
final class ScriptManager {
	private static final Comparator<ScriptFile> BY_NAME =
			Comparator.comparing(ScriptFile::name, String.CASE_INSENSITIVE_ORDER).thenComparing(ScriptFile::name);

	/** A compiled script. It's kept while it runs, to go back to when the next version doesn't load. */
	private record Version(Map<String, byte[]> classes, String mainClass) {}

	private record Running(Version version, ScriptRuntime runtime) {}

	/** What came out of compiling a file: a version, or errors. */
	private record Build(String name, Version version, List<CompileError> errors) {}

	private final Path scriptsFolder;
	private final ScriptCompiler compiler;
	private final Variables variables;
	private final Platform platform;
	private final ErrorReporter reporter;
	private final ClassLoader parent;
	private final Plugin plugin;

	private final Map<String, Running> running = new LinkedHashMap<>();
	/** What went wrong the last time a script was loaded, by name. */
	private final Map<String, String> problems = new HashMap<>();
	private boolean busy;

	/** @param parent where scripts find the classes of the server and of plugins */
	ScriptManager(Path scriptsFolder, ScriptCompiler compiler, Variables variables, Platform platform,
			ErrorReporter reporter, ClassLoader parent, Plugin plugin) {
		this.scriptsFolder = scriptsFolder;
		this.compiler = compiler;
		this.variables = variables;
		this.platform = platform;
		this.reporter = reporter;
		this.parent = parent;
		this.plugin = plugin;
	}

	/** Every script file, also the disabled ones. */
	List<ScriptFile> scan() {
		if (Files.notExists(scriptsFolder)) return List.of();
		try (Stream<Path> files = Files.walk(scriptsFolder, FileVisitOption.FOLLOW_LINKS)) {
			return files.filter(file -> file.toString().endsWith(ScriptFile.EXTENSION) && Files.isRegularFile(file))
					.map(file -> ScriptFile.of(scriptsFolder, file))
					.sorted(BY_NAME)
					.toList();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	boolean isLoaded(String name) {
		return running.containsKey(name);
	}

	List<ScriptStatus> status() {
		return known().stream().map(this::status).toList();
	}

	private ScriptStatus status(ScriptFile file) {
		String name = file.name();
		if (!file.enabled()) return new ScriptStatus(name, ScriptStatus.State.DISABLED, "");
		String problem = problems.get(name);
		if (problem != null) {
			String old = isLoaded(name) ? " (the old version is running)" : "";
			return new ScriptStatus(name, ScriptStatus.State.FAILED, problem + old);
		}
		return new ScriptStatus(name, isLoaded(name) ? ScriptStatus.State.LOADED : ScriptStatus.State.NEW, "");
	}

	/** The script files, and the scripts that still run after their file was deleted. */
	private List<ScriptFile> known() {
		List<ScriptFile> known = new ArrayList<>(scan());
		Set<String> enabled = known.stream().filter(ScriptFile::enabled).map(ScriptFile::name).collect(Collectors.toSet());
		for (String name : running.keySet()) {
			if (!enabled.contains(name)) {
				known.add(new ScriptFile(name, scriptsFolder.resolve(name + ScriptFile.EXTENSION), true));
			}
		}
		known.sort(BY_NAME);
		return known;
	}

	/** Loads every script and only returns when that's done, for when the server starts. */
	void loadAll() {
		busy = true;
		try {
			long start = System.nanoTime();
			installAll("Loaded", enabledFiles().stream().map(this::build).toList(), start, null);
		} finally {
			busy = false;
		}
	}

	/** @param who hears how it went, null for only the console */
	void reload(String typedName, CommandSender who) {
		if (refuseWhenBusy(who)) return;
		ScriptFile file = find(typedName, true, who);
		if (file == null || unloadIfFileIsGone(file, who)) return;
		if (!file.enabled()) {
			tell(who, false, file.name() + " is disabled. Use /script enable " + file.name() + ".");
			return;
		}
		long start = System.nanoTime();
		buildThen(List.of(file), builds -> {
			String problem = install(builds.getFirst(), who);
			tell(who, problem == null, problem != null ? problem : "Reloaded " + file.name() + " in " + millisSince(start) + ".");
		});
	}

	void reloadAll(CommandSender who) {
		if (refuseWhenBusy(who)) return;
		long start = System.nanoTime();
		List<ScriptFile> files = enabledFiles();
		buildThen(files, builds -> {
			Set<String> names = files.stream().map(ScriptFile::name).collect(Collectors.toSet());
			List.copyOf(running.keySet()).stream().filter(name -> !names.contains(name)).forEach(this::unload);
			problems.keySet().retainAll(names);
			installAll("Reloaded", builds, start, who);
		});
	}

	void enable(String typedName, CommandSender who) {
		if (refuseWhenBusy(who)) return;
		ScriptFile file = find(typedName, false, who);
		if (file == null || unloadIfFileIsGone(file, who)) return;
		if (file.enabled()) {
			tell(who, false, file.name() + " is already enabled.");
		} else if (file.disabledFolder() != null) {
			tell(who, false, file.name() + " is in a disabled folder (" + file.disabledFolder()
					+ "). Rename the folder to enable it.");
		} else if (rename(file, "enable", file.shortName() + ScriptFile.EXTENSION, who)) {
			ScriptFile renamed = new ScriptFile(
					file.name(), file.path().resolveSibling(file.shortName() + ScriptFile.EXTENSION), true);
			buildThen(List.of(renamed), builds -> {
				String problem = install(builds.getFirst(), who);
				tell(who, problem == null, problem != null ? problem : "Enabled " + file.name() + ".");
			});
		}
	}

	void disable(String typedName, CommandSender who) {
		if (refuseWhenBusy(who)) return;
		ScriptFile file = find(typedName, true, who);
		if (file == null || unloadIfFileIsGone(file, who)) return;
		if (!file.enabled()) {
			tell(who, false, file.name() + " is already disabled.");
		} else if (rename(file, "disable", "-" + file.shortName() + ScriptFile.EXTENSION, who)) {
			unload(file.name());
			problems.remove(file.name());
			tell(who, true, "Disabled " + file.name() + ".");
		}
	}

	void unloadAll() {
		List.copyOf(running.keySet()).reversed().forEach(this::unload);
	}

	private boolean refuseWhenBusy(CommandSender who) {
		if (busy) tell(who, false, "A reload is already running.");
		return busy;
	}

	private List<ScriptFile> enabledFiles() {
		return scan().stream().filter(ScriptFile::enabled).toList();
	}

	/**
	 * Finds a script by what someone typed: its full name, or without the folder if that's clear enough. Says so when
	 * there isn't exactly one.
	 *
	 * @param enabled which one to take when a file and its disabled copy have the same name
	 */
	private ScriptFile find(String typedName, boolean enabled, CommandSender who) {
		String name = typedName.endsWith(ScriptFile.EXTENSION)
				? typedName.substring(0, typedName.length() - ScriptFile.EXTENSION.length()) : typedName;
		List<ScriptFile> known = known();
		List<ScriptFile> found = matching(known, file -> file.name().equals(name));
		if (found.isEmpty()) found = matching(known, file -> file.name().equalsIgnoreCase(name));
		if (found.isEmpty()) found = matching(known, file -> file.shortName().equalsIgnoreCase(name));
		List<ScriptFile> preferred = matching(found, file -> file.enabled() == enabled);
		if (!preferred.isEmpty()) found = preferred;

		if (found.size() == 1) return found.getFirst();
		tell(who, false, found.isEmpty() ? "There's no script called " + name + "."
				: name + " could mean " + found.stream().map(ScriptFile::name).collect(Collectors.joining(" or "))
						+ ". Use the full name.");
		return null;
	}

	private static List<ScriptFile> matching(List<ScriptFile> files, Predicate<ScriptFile> filter) {
		return files.stream().filter(filter).toList();
	}

	private boolean unloadIfFileIsGone(ScriptFile file, CommandSender who) {
		if (Files.exists(file.path())) return false;
		unload(file.name());
		problems.remove(file.name());
		tell(who, true, file.shortName() + ScriptFile.EXTENSION + " is gone, so " + file.name() + " was unloaded.");
		return true;
	}

	private boolean rename(ScriptFile file, String what, String fileName, CommandSender who) {
		try {
			Files.move(file.path(), file.path().resolveSibling(fileName));
			return true;
		} catch (FileAlreadyExistsException e) {
			tell(who, false, "Can't " + what + " " + file.name() + ": there's already a file called " + fileName + ".");
		} catch (IOException e) {
			tell(who, false, "Can't " + what + " " + file.name() + ": its file can't be renamed (" + e + ").");
		}
		return false;
	}

	/** Compiles without holding up the server, and goes on with the results on the main thread. */
	private void buildThen(List<ScriptFile> files, Consumer<List<Build>> next) {
		busy = true;
		platform.runAsync(() -> {
			List<Build> builds = files.stream().map(this::build).toList();
			platform.runSync(() -> {
				try {
					next.accept(builds);
				} finally {
					busy = false;
				}
			});
		});
	}

	private Build build(ScriptFile file) {
		String name = file.name();
		if (!SourceVersion.isIdentifier(file.shortName()) || SourceVersion.isKeyword(file.shortName())) {
			return failed(name, "a Java class can't have this name. Name the file after its class, like MyScript.java.");
		}
		try {
			CompileResult result = compiler.compile(ScriptSource.of(name, Files.readString(file.path())));
			if (!result.ok()) return new Build(name, null, result.errors());
			List<String> scripts = scriptClasses(result.classes());
			if (scripts.isEmpty()) return failed(name, "it has no class that extends Script.");
			if (scripts.size() > 1) {
				return failed(name, "it has more than one class that extends Script: " + String.join(", ", scripts) + ".");
			}
			return new Build(name, new Version(result.classes(), scripts.getFirst()), List.of());
		} catch (CharacterCodingException e) {
			return failed(name, "it isn't saved as UTF-8 text.");
		} catch (Throwable e) {
			// Whatever this is, the reload has to finish: otherwise nothing could be reloaded anymore.
			platform.log(Level.SEVERE, "Couldn't compile " + name, e);
			return failed(name, "it can't be compiled: " + e);
		}
	}

	private List<String> scriptClasses(Map<String, byte[]> classes) throws ClassNotFoundException {
		return new ScriptClassLoader(classes, parent).topLevelClasses().stream()
				.filter(type -> Script.class.isAssignableFrom(type) && !Modifier.isAbstract(type.getModifiers()))
				.map(Class::getName)
				.toList();
	}

	private static Build failed(String name, String reason) {
		return new Build(name, null, List.of(new CompileError(0, 0, reason, "")));
	}

	private void installAll(String verb, List<Build> builds, long start, CommandSender who) {
		List<String> failed = builds.stream().filter(build -> install(build, who) != null).map(Build::name).toList();
		int loaded = builds.size() - failed.size();
		tell(who, failed.isEmpty(), verb + " " + count(loaded, "script") + " in " + millisSince(start) + "."
				+ (failed.isEmpty() ? "" : " " + failed.size() + " failed: " + String.join(", ", failed) + "."));
	}

	/**
	 * Replaces the running version of a script. When the new one doesn't work, the old one stays or comes back.
	 *
	 * @return what went wrong, or null
	 */
	private String install(Build build, CommandSender who) {
		String name = build.name();
		Running old = running.get(name);
		if (build.version() == null) {
			String fileName = name + ScriptFile.EXTENSION;
			reporter.compileErrors(fileName, build.errors(), who);
			problems.put(name, ErrorReporter.formatCompileError(fileName, build.errors().getFirst()).getFirst());
			String errors = " (" + count(build.errors().size(), "error") + ")";
			return old == null ? name + " didn't load" + errors + "."
					: name + " didn't reload" + errors + "; the old version is still running.";
		}
		unload(name);
		String problem = start(name, build.version(), who);
		if (problem == null) {
			problems.remove(name);
			return null;
		}
		problems.put(name, problem);
		if (old == null) return name + " failed to load.";
		return start(name, old.version(), who) == null
				? name + " failed to load; the old version was loaded again."
				: name + " failed to load, and so did the old version.";
	}

	/** @return the error, or null when the script runs now */
	private String start(String name, Version version, CommandSender who) {
		String fileName = name + ScriptFile.EXTENSION;
		reporter.forget(fileName);
		ScriptClassLoader loader = new ScriptClassLoader(version.classes(), parent);
		ScriptRuntime runtime = new ScriptRuntime(name, platform, variables, reporter, loader, plugin);
		try {
			runtime.start(loader.loadClass(version.mainClass()).asSubclass(Script.class));
			running.put(name, new Running(version, runtime));
			return null;
		} catch (Throwable error) {
			int line = StackLines.scriptLine(error, loader);
			reporter.loadError(fileName, line, error, who);
			return ErrorReporter.formatError(fileName, line, "load", error);
		}
	}

	private void unload(String name) {
		Running script = running.remove(name);
		if (script != null) script.runtime().close();
	}

	private void tell(CommandSender who, boolean good, String text) {
		if (who == null) platform.log(good ? Level.INFO : Level.WARNING, text, null);
		else who.sendMessage(Component.text(text, good ? NamedTextColor.GREEN : NamedTextColor.RED));
	}

	private static String count(int amount, String what) {
		return amount + " " + what + (amount == 1 ? "" : "s");
	}

	private static String millisSince(long start) {
		return (System.nanoTime() - start) / 1_000_000 + " ms";
	}
}
