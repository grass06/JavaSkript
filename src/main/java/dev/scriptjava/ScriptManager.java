package dev.scriptjava;

import dev.scriptjava.ScriptBuilder.Build;
import dev.scriptjava.ScriptBuilder.Builds;
import dev.scriptjava.ScriptBuilder.Shared;
import dev.scriptjava.ScriptBuilder.Version;
import dev.scriptjava.SourceFolder.Stamp;
import dev.scriptjava.internal.CompileError;
import dev.scriptjava.internal.ScriptClassLoader;
import dev.scriptjava.internal.ScriptCompiler;
import dev.scriptjava.internal.StackLines;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.lang.model.SourceVersion;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;

/**
 * Knows which scripts there are and which ones run, and swaps them while the server is on. Use it from the main thread.
 * Compiling a reload happens on another one.
 */
final class ScriptManager {
	private record Running(Version version, ScriptRuntime runtime) {}

	/** Why a script isn't running, or not its newest version: it has compile errors, or an error when it was loaded. */
	private record Problem(Build build, String text) {
		/** Whether other shared code could solve it. */
		boolean needsShared() {
			return build.version() == null || build.version().usesShared();
		}
	}

	/** How the files in all folders are at one moment. */
	private record Look(Map<ScriptFile, Stamp> scripts, Map<ScriptFile, Stamp> shared, Map<String, Stamp> settings) {}

	/** What the names of settings start with in messages. */
	static final String SETTINGS = "settings/";
	/** A folder in it can have almost any name, and the file has the one of a class. */
	private static final Pattern NEW_NAME = Pattern.compile("(?:[^-./\\\\:*?\"<>|][^/\\\\:*?\"<>|]*/)*[A-Za-z_]\\w*");

	private final SourceFolder scripts;
	private final SourceFolder sharedFiles;
	private final SettingsFolder settings;
	private final ScriptBuilder builder;
	private final CodeRunner codeRunner;
	private final Platform platform;
	private final ErrorReporter reporter;

	private final Map<String, Running> running = new LinkedHashMap<>();
	/** What went wrong the last time a script was loaded, by name. */
	private final Map<String, Problem> problems = new HashMap<>();
	private Shared shared = Shared.NOTHING;
	/** What went wrong the last time the shared code was compiled, or null. */
	private String sharedProblem;
	private boolean busy;
	private Look lastLook;
	private boolean cantLook;

	/** @param server where scripts find the classes of the server and of plugins */
	ScriptManager(Path scriptsFolder, Path sharedFolder, Path settingsFolder, ScriptCompiler compiler, Platform platform,
			ErrorReporter reporter, ClassLoader server, Libraries libraries) {
		this.scripts = new SourceFolder(scriptsFolder);
		this.sharedFiles = new SourceFolder(sharedFolder);
		this.settings = new SettingsFolder(settingsFolder);
		this.builder = new ScriptBuilder(scripts, sharedFiles, compiler, platform, server, libraries);
		this.codeRunner = new CodeRunner(new CodeBuilder(builder), platform, reporter);
		this.platform = platform;
		this.reporter = reporter;
	}

	/** Every script file, also the disabled ones. */
	List<ScriptFile> scan() {
		return scripts.files();
	}

	/** The files with code that scripts share. */
	List<ScriptFile> sharedFiles() {
		return sharedFiles.enabledFiles();
	}

	boolean isLoaded(String name) {
		return running.containsKey(name);
	}

	List<ScriptStatus> status() {
		List<ScriptStatus> status = new ArrayList<>(known().stream().map(this::status).toList());
		for (ScriptFile file : sharedFiles()) status.add(new ScriptStatus(file.name(), ScriptStatus.State.SHARED, ""));
		if (sharedProblem != null) status.add(new ScriptStatus("shared", ScriptStatus.State.FAILED, sharedProblem()));
		return status;
	}

	/** The script that someone means with this name. When there isn't exactly one, they hear why, and it's null. */
	ScriptStatus status(String typedName, CommandSender who) {
		String name = withoutExtension(typedName);
		ScriptFile file = onlyOne(find(name, true), name, who);
		return file == null ? null : status(file);
	}

	/**
	 * The file that someone means, to change what's in it: a script, "shared/Money", or "settings/Shop". When there isn't
	 * exactly one, they hear why, and it's null.
	 */
	Editable fileToEdit(String typedName, CommandSender who) {
		String name = withoutExtension(typedName);
		List<ScriptFile> found = find(name, true);
		if (found.isEmpty() && name.toLowerCase(Locale.ROOT).startsWith(SETTINGS)) {
			String script = name.substring(SETTINGS.length()).replaceFirst("\\.yml$", "");
			ScriptFile file = onlyOne(find(script, true), script, who);
			if (file == null) return null;
			if (hasSettings(file.name())) {
				return new Editable(SETTINGS + file.name(), SETTINGS + file.name() + ".yml", settings.file(file.name()), file.enabled() ? file.name() : null);
			}
			tell(who, false, file.name() + " has no settings.");
			return null;
		}
		if (found.isEmpty()) {
			found = findShared(name).stream().map(file -> new ScriptFile(ScriptBuilder.SHARED + file.name(), file.path(), true)).toList();
		}
		ScriptFile file = onlyOne(found, name, who);
		return file == null ? null
				: new Editable(file.name(), file.name() + ScriptFile.EXTENSION, file.path(), file.enabled() ? file.name() : null);
	}

	/** Whether there's a file with the settings of this script. */
	boolean hasSettings(String script) {
		return Files.exists(settings.file(script));
	}

	/** What's wrong with a script or with shared code since it was loaded for the last time, or null. */
	String problem(String name) {
		if (known().stream().anyMatch(file -> file.enabled() && file.name().equals(name))) {
			ScriptStatus status = status(scripts.file(name));
			return status.state() == ScriptStatus.State.FAILED ? status.detail() : null;
		}
		return name.startsWith(ScriptBuilder.SHARED) && sharedProblem != null ? sharedProblem() : null;
	}

	private String sharedProblem() {
		return sharedProblem + (shared == Shared.NOTHING ? "" : " (the old version is used)");
	}

	/** The running version of a script. Null when it doesn't run. */
	ScriptRuntime runtime(String name) {
		Running script = running.get(name);
		return script == null ? null : script.runtime();
	}

	private ScriptStatus status(ScriptFile file) {
		String name = file.name();
		if (!file.enabled()) return new ScriptStatus(name, ScriptStatus.State.DISABLED, "");
		Problem problem = problems.get(name);
		if (problem != null) {
			String old = isLoaded(name) ? " (the old version is running)" : "";
			return new ScriptStatus(name, ScriptStatus.State.FAILED, problem.text() + old);
		}
		return new ScriptStatus(name, isLoaded(name) ? ScriptStatus.State.LOADED : ScriptStatus.State.NEW, "");
	}

	/** The script files, and the scripts that still run after their file was deleted. */
	private List<ScriptFile> known() {
		List<ScriptFile> known = new ArrayList<>(scan());
		Set<String> enabled = known.stream().filter(ScriptFile::enabled).map(ScriptFile::name).collect(Collectors.toSet());
		for (String name : running.keySet()) {
			if (!enabled.contains(name)) known.add(scripts.file(name));
		}
		known.sort(ScriptFile.BY_NAME);
		return known;
	}

	/** Loads every script and only returns when that's done, for when the server starts. */
	void loadAll() {
		busy = true;
		try {
			long start = System.nanoTime();
			Builds builds = builder.build(shared, true, true, scripts.enabledFiles(), List.of());
			swapShared(builds, null);
			installAll("Loaded", "", builds.scripts(), start, null);
		} finally {
			busy = false;
		}
	}

	/** @param who hears how it went, null for the console and all admins */
	void reload(String typedName, CommandSender who) {
		reload(typedName, who, () -> {});
	}

	/** @param done what to do then, also when it didn't work */
	void reload(String typedName, CommandSender who, Runnable done) {
		String name = withoutExtension(typedName);
		List<ScriptFile> found = busy ? List.of() : find(name, true);
		if (!busy && found.isEmpty() && !findShared(name).isEmpty()) {
			update("Reloaded", List.of(), who, done);
			return;
		}
		ScriptFile file = refuseWhenBusy(who) ? null : onlyOne(found, name, who);
		if (file != null && !unloadIfFileIsGone(file, who)) {
			if (file.enabled()) {
				update("Reloaded", List.of(file), who, done);
				return;
			}
			tell(who, false, file.name() + " is disabled. Use /script enable " + file.name() + ".");
		}
		done.run();
	}

	void reloadAll(CommandSender who) {
		if (refuseWhenBusy(who)) return;
		long start = System.nanoTime();
		List<ScriptFile> files = scripts.enabledFiles();
		buildThen(true, true, files, List.of(), builds -> {
			codeRunner.stop();
			Set<String> names = files.stream().map(ScriptFile::name).collect(Collectors.toSet());
			List.copyOf(running.keySet()).stream().filter(name -> !names.contains(name)).forEach(this::unload);
			problems.keySet().retainAll(names);
			swapShared(builds, who);
			installAll("Reloaded", "", builds.scripts(), start, who);
		});
	}

	void enable(String typedName, CommandSender who) {
		if (refuseWhenBusy(who)) return;
		String name = withoutExtension(typedName);
		ScriptFile file = onlyOne(find(name, false), name, who);
		if (file == null || unloadIfFileIsGone(file, who)) return;
		if (file.enabled()) {
			tell(who, false, file.name() + " is already enabled.");
		} else if (file.disabledFolder() != null) {
			tell(who, false, file.name() + " is in a disabled folder (" + file.disabledFolder()
					+ "). Rename the folder to enable it.");
		} else if (rename(file, "enable", scripts.file(file.name()).path(), who)) {
			update("Enabled", List.of(scripts.file(file.name())), who, () -> {});
		}
	}

	/**
	 * Writes the file of a new script and loads it.
	 *
	 * @param code gives it for the name of the class
	 * @param done what to say then, after "Shop is in scripts/Shop.java now"
	 * @return null when that didn't work, and they heard why
	 */
	ScriptFile create(String typedName, UnaryOperator<String> code, UnaryOperator<String> done, CommandSender who) {
		if (refuseWhenBusy(who)) return null;
		String name = withoutExtension(typedName);
		String className = name.substring(name.lastIndexOf('/') + 1);
		if (!NEW_NAME.matcher(name).matches() || !SourceVersion.isName(className)) {
			tell(who, false, "'" + typedName + "' can't be the name of a script. Use letters, numbers and _, like Shop.");
			return null;
		}
		ScriptFile file = scripts.file(name);
		if (!write(file, file.path(), code.apply(className), who)) return null;
		tell(who, true, name + " is in scripts/" + name + ScriptFile.EXTENSION + " now" + done.apply(className) + ".");
		update("Loaded", List.of(file), who, () -> {});
		return file;
	}

	/**
	 * Writes the file of a script that doesn't run before someone enables it.
	 *
	 * @return false when that didn't work, and they heard why
	 */
	boolean addDisabled(String name, String code, CommandSender who) {
		ScriptFile file = scripts.file(name);
		return write(file, disabled(file), code, who);
	}

	/** Makes the file of a new script. When that isn't possible, they hear why. */
	private boolean write(ScriptFile file, Path path, String code, CommandSender who) {
		List<ScriptFile> same = matching(known(), known -> known.name().equalsIgnoreCase(file.name()));
		if (!same.isEmpty()) {
			tell(who, false, "There's a script called " + same.getFirst().name() + " already.");
			return false;
		}
		try {
			Files.createDirectories(path.getParent());
			Files.writeString(path, code, StandardOpenOption.CREATE_NEW);
			return true;
		} catch (IOException e) {
			tell(who, false, "Can't write " + file.name() + ScriptFile.EXTENSION + ": " + e);
			return false;
		}
	}

	void disable(String typedName, CommandSender who) {
		if (refuseWhenBusy(who)) return;
		String name = withoutExtension(typedName);
		ScriptFile file = onlyOne(find(name, true), name, who);
		if (file == null || unloadIfFileIsGone(file, who)) return;
		if (!file.enabled()) {
			tell(who, false, file.name() + " is already disabled.");
		} else if (rename(file, "disable", disabled(file), who)) {
			unload(file.name());
			problems.remove(file.name());
			tell(who, true, "Disabled " + file.name() + ".");
		}
	}

	/**
	 * Loads what was saved since it was last compiled, also when that's only its settings, and unloads what's gone. A file
	 * that still changes has to wait, because someone may be writing it. Call this every now and then, from another thread.
	 */
	synchronized void lookForChanges() {
		Look now;
		try {
			now = new Look(scripts.look(), sharedFiles.look(), settings.look());
			cantLook = false;
		} catch (IOException | RuntimeException e) {
			if (!cantLook) platform.log(Level.WARNING, "Can't look for changed scripts: " + e, null);
			cantLook = true;
			return;
		}
		boolean settled = now.equals(lastLook);
		lastLook = now;
		if (!settled || scripts.isUpToDate(now.scripts()) && sharedFiles.isUpToDate(now.shared())
				&& settings.isUpToDate(now.settings())) return;
		platform.runSync(() -> loadSaved(now));
	}

	private void loadSaved(Look now) {
		// The next look sees the same.
		if (busy) return;
		for (ScriptFile file : scripts.takeGoneFiles(now.scripts())) {
			problems.remove(file.name());
			if (!isLoaded(file.name())) continue;
			unload(file.name());
			tell(null, true, Files.exists(disabled(file)) ? "Disabled " + file.name() + "." : goneText(file));
		}
		boolean newShared = !sharedFiles.takeGoneFiles(now.shared()).isEmpty() | !sharedFiles.isUpToDate(now.shared());
		List<ScriptFile> saved = Stream.concat(scripts.savedFiles(now.scripts()).stream(),
				settings.takeChanged(now.settings()).stream().map(scripts::file).filter(now.scripts()::containsKey))
				.distinct().sorted(ScriptFile.BY_NAME).toList();
		if (newShared || !saved.isEmpty()) update("Reloaded", saved, null, () -> {});
	}

	/** Runs code that someone typed. What it starts goes on until the next code runs, or until everything is reloaded. */
	void run(String code, CommandSender who) {
		codeRunner.run(code, shared, who);
	}

	void unloadAll() {
		codeRunner.stop();
		List.copyOf(running.keySet()).reversed().forEach(this::unload);
	}

	private boolean refuseWhenBusy(CommandSender who) {
		if (busy) tell(who, false, "A reload is already running.");
		return busy;
	}

	private static String withoutExtension(String typedName) {
		return typedName.endsWith(ScriptFile.EXTENSION)
				? typedName.substring(0, typedName.length() - ScriptFile.EXTENSION.length()) : typedName;
	}

	/**
	 * Finds scripts by what someone typed: the full name, or without the folder.
	 *
	 * @param enabled which one to take when a file and its disabled copy have the same name
	 */
	private List<ScriptFile> find(String name, boolean enabled) {
		List<ScriptFile> known = known();
		List<ScriptFile> found = matching(known, file -> file.name().equals(name));
		if (found.isEmpty()) found = matching(known, file -> file.name().equalsIgnoreCase(name));
		if (found.isEmpty()) found = matching(known, file -> file.isCalled(name));
		List<ScriptFile> preferred = matching(found, file -> file.enabled() == enabled);
		return preferred.isEmpty() ? found : preferred;
	}

	private static List<ScriptFile> matching(List<ScriptFile> files, Predicate<ScriptFile> filter) {
		return files.stream().filter(filter).toList();
	}

	/** Says so when there isn't exactly one, and returns null then. */
	private ScriptFile onlyOne(List<ScriptFile> found, String name, CommandSender who) {
		if (found.size() == 1) return found.getFirst();
		tell(who, false, found.isEmpty() ? "There's no script called " + name + "."
				: name + " could mean " + found.stream().map(ScriptFile::name).collect(Collectors.joining(" or "))
						+ ". Use the full name.");
		return null;
	}

	/** The shared files that someone can mean with this, with or without "shared/" in front. */
	private List<ScriptFile> findShared(String name) {
		boolean full = name.regionMatches(true, 0, ScriptBuilder.SHARED, 0, ScriptBuilder.SHARED.length());
		String inFolder = full ? name.substring(ScriptBuilder.SHARED.length()) : name;
		return matching(sharedFiles(), file -> file.isCalled(inFolder));
	}

	private boolean unloadIfFileIsGone(ScriptFile file, CommandSender who) {
		if (Files.exists(file.path())) return false;
		unload(file.name());
		problems.remove(file.name());
		tell(who, true, goneText(file));
		return true;
	}

	private static String goneText(ScriptFile file) {
		return file.shortName() + ScriptFile.EXTENSION + " is gone, so " + file.name() + " was unloaded.";
	}

	/** Where a script's file goes when it's turned off. */
	private static Path disabled(ScriptFile file) {
		return file.path().resolveSibling("-" + file.shortName() + ScriptFile.EXTENSION);
	}

	private boolean rename(ScriptFile file, String what, Path newPath, CommandSender who) {
		try {
			Files.move(file.path(), newPath);
			return true;
		} catch (FileAlreadyExistsException e) {
			tell(who, false, "Can't " + what + " " + file.name() + ": there's already a file called " + newPath.getFileName() + ".");
		} catch (IOException e) {
			tell(who, false, "Can't " + what + " " + file.name() + ": its file can't be renamed (" + e + ").");
		}
		return false;
	}

	/**
	 * Loads scripts again. When the shared code changed that goes first, and the scripts that need it come along.
	 *
	 * @param verb for the message, like "Reloaded"
	 * @param files the scripts, or none when it's about the shared code itself
	 * @param done what to do then
	 */
	private void update(String verb, List<ScriptFile> files, CommandSender who, Runnable done) {
		long start = System.nanoTime();
		Set<String> names = files.stream().map(ScriptFile::name).collect(Collectors.toSet());
		List<ScriptFile> needShared = scripts.enabledFiles().stream().filter(file -> needsShared(file.name())).toList();
		buildThen(files.isEmpty(), false, files, needShared, builds -> {
			boolean newShared = swapShared(builds, who);
			List<Build> all = builds.scripts().stream()
					.filter(build -> names.contains(build.name()) || !failedTheSameWay(build)).toList();
			if (newShared) {
				installAll(verb, "the shared code", all, start, who);
			} else if (all.size() == 1) {
				String name = all.getFirst().name();
				String did = verb.equals("Reloaded") && !isLoaded(name) ? "Loaded" : verb;
				String problem = install(all.getFirst(), who);
				tell(who, problem == null, problem != null ? problem : did + " " + name + " in " + millisSince(start) + ".");
			} else if (!all.isEmpty()) {
				installAll(verb, "", all, start, who);
			}
			done.run();
		});
	}

	/** Whether a script has to be loaded again when the shared code is new. */
	private boolean needsShared(String name) {
		Running script = running.get(name);
		Problem problem = problems.get(name);
		return script != null && script.version().usesShared() || problem != null && problem.needsShared();
	}

	private boolean failedTheSameWay(Build build) {
		Problem problem = problems.get(build.name());
		return build.version() == null && problem != null && build.errors().equals(problem.build().errors());
	}

	/** Compiles without holding up the server, and goes on with the results on the main thread. */
	private void buildThen(boolean startOver, boolean newLibraries, List<ScriptFile> files, List<ScriptFile> needShared,
			Consumer<Builds> next) {
		busy = true;
		Shared old = shared;
		platform.runAsync(() -> {
			Builds builds = builder.build(old, startOver, newLibraries, files, needShared);
			platform.runSync(() -> {
				try {
					next.accept(builds);
				} finally {
					busy = false;
				}
			});
		});
	}

	/** @return whether scripts have to use new shared code from now on */
	private boolean swapShared(Builds builds, CommandSender who) {
		List<CompileError> errors = builds.sharedErrors();
		if (errors.isEmpty()) {
			sharedProblem = null;
		} else {
			reporter.compileErrors(errors, who);
			sharedProblem = ErrorReporter.formatCompileError(errors.getFirst()).getFirst();
			tell(who, false, "The shared code " + (shared == Shared.NOTHING ? "didn't load" + count(errors) + "."
					: "didn't reload" + count(errors) + "; the old version is still used."));
		}
		boolean isNew = shared != builds.shared();
		shared = builds.shared();
		return isNew;
	}

	/** @param also what was loaded before the scripts, may be empty */
	private void installAll(String verb, String also, List<Build> builds, long start, CommandSender who) {
		List<String> failed = builds.stream().filter(build -> install(build, who) != null).map(Build::name).toList();
		String loaded = Plural.of(builds.size() - failed.size(), "script");
		String what = also.isEmpty() ? loaded : builds.isEmpty() ? also : also + " and " + loaded;
		tell(who, failed.isEmpty(), verb + " " + what + " in " + millisSince(start) + "."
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
			reporter.compileErrors(build.errors(), who);
			problems.put(name, new Problem(build, ErrorReporter.formatCompileError(build.errors().getFirst()).getFirst()));
			return old == null ? name + " didn't load" + count(build.errors()) + "."
					: name + " didn't reload" + count(build.errors()) + "; the old version is still running.";
		}
		unload(name);
		String problem = start(name, build.version(), settings.of(name), who);
		if (problem == null) {
			problems.remove(name);
			return null;
		}
		problems.put(name, new Problem(build, problem));
		if (old == null) return name + " failed to load.";
		// It may be the new settings that are wrong, so it keeps the ones it had.
		return start(name, old.version(), old.runtime().settings(), who) == null
				? name + " failed to load; the old version was loaded again."
				: name + " failed to load, and so did the old version.";
	}

	private static String count(List<CompileError> errors) {
		return " (" + Plural.of(errors.size(), "error") + ")";
	}

	/** @return the error, or null when the script runs now */
	private String start(String name, Version version, ScriptSettings settings, CommandSender who) {
		String fileName = name + ScriptFile.EXTENSION;
		reporter.forget(fileName);
		ScriptClassLoader loader = version.newLoader();
		ScriptRuntime runtime = new ScriptRuntime(name, fileName, platform, reporter, loader, settings);
		try {
			runtime.start(loader.loadClass(version.mainClass()).asSubclass(Script.class));
			running.put(name, new Running(version, runtime));
			return null;
		} catch (Throwable error) {
			String place = StackLines.place(error, fileName, loader);
			reporter.startError(place, "load", error, who);
			return ErrorReporter.formatError(place, "load", error);
		}
	}

	private void unload(String name) {
		Running script = running.remove(name);
		if (script != null) script.runtime().close();
	}

	private void tell(CommandSender who, boolean good, String text) {
		Component message = Component.text(text, good ? NamedTextColor.GREEN : NamedTextColor.RED);
		if (who != null) {
			who.sendMessage(message);
		} else {
			platform.log(good ? Level.INFO : Level.WARNING, text, null);
			platform.tellAdmins(message);
		}
	}

	private static String millisSince(long start) {
		return (System.nanoTime() - start) / 1_000_000 + " ms";
	}
}
