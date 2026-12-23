package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.ScriptStatus.State;
import dev.scriptjava.internal.ScriptCompiler;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ScriptManagerTest {
	private static final ScriptCompiler COMPILER = new ScriptCompiler(TestClasspath.paths());

	@TempDir
	private Path folder;
	private final FakePlatform platform = new FakePlatform();
	private final FakeSender steve = FakeSender.player("Steve");
	private ScriptManager manager;

	@BeforeEach
	void setUp() {
		manager = manager(folder, getClass().getClassLoader());
	}

	private ScriptManager manager(Path folder, ClassLoader parent) {
		return new ScriptManager(folder, COMPILER, new Variables(), platform, new ErrorReporter(platform, () -> 0), parent, null);
	}

	@AfterAll
	static void close() {
		COMPILER.close();
	}

	@Test
	void scansFoldersAndDisabledFiles() throws IOException {
		write("Welcome.java", "");
		write("-Old.java", "");
		write("games/Parkour.java", "");
		write("games/--Race.java", "");
		write("-unused/Shop.java", "");
		write("notes.txt", "");
		assertEquals(List.of(
				new ScriptFile("-unused/Shop", folder.resolve("-unused/Shop.java"), false),
				new ScriptFile("games/Parkour", folder.resolve("games/Parkour.java"), true),
				new ScriptFile("games/Race", folder.resolve("games/--Race.java"), false),
				new ScriptFile("Old", folder.resolve("-Old.java"), false),
				new ScriptFile("Welcome", folder.resolve("Welcome.java"), true)), manager.scan());
		Files.walk(folder).sorted(java.util.Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
		assertEquals(List.of(), manager.scan());
	}

	@Test
	void startupLoadsGoodScriptsAndReportsBadOnes() throws IOException {
		write("Good.java", says("Good", "hi"));
		write("games/Also.java", says("Also", "hello"));
		write("Bad.java", script("Bad", "nonsense();"));
		write("Fails.java", script("Fails", "Integer.parseInt(\"x\");"));
		write("-Off.java", says("Off", "never"));
		manager.loadAll();

		List<String> logged = platform.logged();
		assertTrue(logged.contains("[Good] hi") && logged.contains("[games/Also] hello"), logged.toString());
		assertTrue(logged.contains("Bad.java line 3: cannot find symbol: method nonsense()"), logged.toString());
		assertTrue(logged.contains("Error in Fails.java line 3 (load): NumberFormatException: For input string: \"x\""), logged.toString());
		assertFalse(logged.toString().contains("never"));
		assertTrue(logged.getLast().matches("Loaded 2 scripts in \\d+ ms\\. 2 failed: Bad, Fails\\."), logged.getLast());
		assertEquals(Level.WARNING, platform.logs.getLast().level());
		assertTrue(manager.isLoaded("Good") && manager.isLoaded("games/Also"));
		assertFalse(manager.isLoaded("Bad") || manager.isLoaded("Fails") || manager.isLoaded("Off"));
	}

	@Test
	void reloadReplacesWithoutDuplicates() throws IOException {
		write("Welcome.java", script("Welcome", """
				on(TestEvent.class, event -> log("old " + event.text()));
				command("greet", (sender, args) -> log("old greet"));
				every(1, () -> log("old tick"));"""));
		manager.loadAll();
		write("Welcome.java", script("Welcome", """
				on(TestEvent.class, event -> log("new " + event.text()));
				command("greet", (sender, args) -> log("new greet"));
				every(1, () -> log("new tick"));"""));
		manager.reload("Welcome", steve.sender());
		assertMessage("Reloaded Welcome in \\d+ ms\\.");

		platform.logs.clear();
		platform.fire(new TestEvent("event"));
		assertEquals(1, platform.commands.size());
		platform.command("greet").execute(steve.sender(), "greet", new String[0]);
		platform.tick(1);
		assertEquals(List.of("[Welcome] new event", "[Welcome] new greet", "[Welcome] new tick"), platform.logged());
	}

	@Test
	void reloadStartsWithFreshState() throws IOException {
		write("Counts.java", """
				public class Counts extends Script {
					static int loads;
					@Override
					public void load() { log("load " + ++loads + ", total " + vars.add("loads", 1)); }
					@Override
					public void unload() { log("unload " + loads); }
				}
				""");
		manager.loadAll();
		platform.logs.clear();
		manager.reload("Counts", null);
		assertEquals(List.of("[Counts] unload 1", "[Counts] load 1, total 2"), platform.logged().subList(0, 2));
	}

	@Test
	void compileErrorKeepsTheOldVersion() throws IOException {
		write("Welcome.java", script("Welcome", "on(TestEvent.class, event -> log(event.text()));"));
		manager.loadAll();
		write("Welcome.java", script("Welcome", "on(TestEvent.class, event -> log(event.txt()));\n int a = \"b\";"));
		manager.reload("Welcome", steve.sender());
		assertEquals("Welcome.java line 3: cannot find symbol: method txt()", steve.messages().getFirst());
		assertEquals("Welcome didn't reload (2 errors); the old version is still running.", steve.messages().getLast());
		platform.fire(new TestEvent("still here"));
		assertEquals("[Welcome] still here", platform.logged().getLast());
		assertTrue(manager.isLoaded("Welcome"));

		write("New.java", "public class New extends Script {}");
		manager.reload("New", steve.sender());
		assertEquals("New didn't load (1 error).", steve.messages().getLast());
	}

	@Test
	void failedLoadBringsTheOldVersionBack() throws IOException {
		write("Welcome.java", script("Welcome", "on(TestEvent.class, event -> log(\"old\"));"));
		manager.loadAll();
		write("Welcome.java", script("Welcome", "on(TestEvent.class, event -> log(\"new\"));\n Integer.parseInt(\"x\");"));
		manager.reload("Welcome", steve.sender());
		assertEquals(List.of("Error in Welcome.java line 4 (load): NumberFormatException: For input string: \"x\"",
				"Welcome failed to load; the old version was loaded again."), steve.messages());
		platform.logs.clear();
		platform.fire(new TestEvent(""));
		assertEquals(List.of("[Welcome] old"), platform.logged());

		write("New.java", script("New", "Integer.parseInt(\"x\");"));
		manager.reload("New", steve.sender());
		assertEquals("New failed to load.", steve.messages().getLast());
		assertFalse(manager.isLoaded("New"));
	}

	@Test
	void oldVersionThatFailsTooIsGone() throws IOException {
		write("Once.java", script("Once", "if (vars.has(\"-ran\")) throw new IllegalStateException(\"again\"); vars.set(\"-ran\", 1);"));
		manager.loadAll();
		assertTrue(manager.isLoaded("Once"));
		write("Once.java", script("Once", "throw new IllegalStateException(\"new\");"));
		manager.reload("Once", steve.sender());
		assertEquals("Once failed to load, and so did the old version.", steve.messages().getLast());
		assertFalse(manager.isLoaded("Once"));
		assertEquals(new ScriptStatus("Once", State.FAILED, "Error in Once.java line 3 (load): IllegalStateException: new"), manager.status().getFirst());
	}

	@Test
	void newFilesCanBeLoaded() throws IOException {
		manager.loadAll();
		write("games/Parkour.java", says("Parkour", "go"));
		manager.reload("parkour.java", steve.sender());
		assertMessage("Reloaded games/Parkour in \\d+ ms\\.");
		assertEquals("[games/Parkour] go", platform.logged().getLast());
	}

	@Test
	void reloadAllLoadsNewScriptsAndDropsDeletedOnes() throws IOException {
		write("Kept.java", says("Kept", "kept 1"));
		write("Gone.java", script("Gone", "on(TestEvent.class, event -> {});"));
		write("Broken.java", says("Broken", "fine"));
		manager.loadAll();
		platform.logs.clear();
		write("Kept.java", says("Kept", "kept 2"));
		write("Added.java", says("Added", "added"));
		write("Broken.java", "class");
		Files.delete(folder.resolve("Gone.java"));
		manager.reloadAll(steve.sender());
		assertTrue(platform.logged().containsAll(List.of("[Kept] kept 2", "[Added] added")), platform.logged().toString());
		assertEquals(List.of(), platform.listeners);
		assertFalse(manager.isLoaded("Gone"));
		assertMessage("Reloaded 2 scripts in \\d+ ms\\. 1 failed: Broken\\.");
	}

	@Test
	void reloadingAScriptWithoutItsFileUnloadsIt() throws IOException {
		write("Gone.java", script("Gone", "on(TestEvent.class, event -> {});"));
		write("Gone2.java", script("Gone2", "on(TestEvent.class, event -> {});"));
		manager.loadAll();
		Files.delete(folder.resolve("Gone.java"));
		Files.delete(folder.resolve("Gone2.java"));
		manager.reload("gone", steve.sender());
		assertEquals("Gone.java is gone, so Gone was unloaded.", steve.messages().getLast());
		manager.disable("Gone2", steve.sender());
		assertEquals("Gone2.java is gone, so Gone2 was unloaded.", steve.messages().getLast());
		assertEquals(List.of(), platform.listeners);
		assertEquals(List.of(), manager.status());
	}

	@Test
	void disableAndEnableRenameTheFile() throws IOException {
		write("games/Shop.java", script("Shop", "on(TestEvent.class, event -> log(\"open\"));"));
		manager.loadAll();
		manager.disable("Shop", steve.sender());
		assertEquals("Disabled games/Shop.", steve.messages().getLast());
		assertTrue(Files.exists(folder.resolve("games/-Shop.java")) && Files.notExists(folder.resolve("games/Shop.java")));
		assertEquals(List.of(), platform.listeners);
		assertFalse(manager.isLoaded("games/Shop"));

		manager.disable("Shop", steve.sender());
		assertEquals("games/Shop is already disabled.", steve.messages().getLast());
		manager.reload("Shop", steve.sender());
		assertEquals("games/Shop is disabled. Use /script enable games/Shop.", steve.messages().getLast());

		manager.enable("shop", steve.sender());
		assertEquals("Enabled games/Shop.", steve.messages().getLast());
		assertTrue(Files.exists(folder.resolve("games/Shop.java")) && Files.notExists(folder.resolve("games/-Shop.java")));
		assertEquals(1, platform.listeners.size());
		manager.enable("shop", steve.sender());
		assertEquals("games/Shop is already enabled.", steve.messages().getLast());
	}

	@Test
	void scriptsInDisabledFoldersNeedTheFolderRenamed() throws IOException {
		write("-old/Shop.java", says("Shop", "x"));
		manager.enable("Shop", steve.sender());
		assertEquals("-old/Shop is in a disabled folder (-old). Rename the folder to enable it.", steve.messages().getLast());
		assertTrue(Files.exists(folder.resolve("-old/Shop.java")));
	}

	@Test
	void renamingNeverOverwritesAFile() throws IOException {
		write("Shop.java", says("Shop", "new"));
		write("-Shop.java", says("Shop", "old"));
		manager.loadAll();
		manager.enable("Shop", steve.sender());
		assertEquals("Can't enable Shop: there's already a file called Shop.java.", steve.messages().getLast());
		manager.disable("Shop", steve.sender());
		assertEquals("Can't disable Shop: there's already a file called -Shop.java.", steve.messages().getLast());
		assertTrue(Files.readString(folder.resolve("Shop.java")).contains("new"));
		assertTrue(Files.readString(folder.resolve("-Shop.java")).contains("old"));
		assertTrue(manager.isLoaded("Shop"));
	}

	@Test
	void sameNameInTwoFoldersMustBeSpelledOut() throws IOException {
		write("a/Shop.java", script("Shop", "on(TestEvent.class, event -> log(\"a\"));"));
		write("b/Shop.java", script("Shop", "on(TestEvent.class, event -> log(\"b\"));"));
		manager.loadAll();
		platform.logs.clear();
		platform.fire(new TestEvent(""));
		assertEquals(List.of("[a/Shop] a", "[b/Shop] b"), platform.logged());
		manager.reload("Shop", steve.sender());
		assertEquals("Shop could mean a/Shop or b/Shop. Use the full name.", steve.messages().getLast());
		manager.reload("b/shop", steve.sender());
		assertMessage("Reloaded b/Shop in \\d+ ms\\.");
	}

	@Test
	void fileNamesMustBeJavaClassNames() throws IOException {
		for (String name : List.of("my-script", "1st", "class", "a b")) {
			write(name + ".java", "public class Anything extends Script { public void load() {} }");
			manager.reload(name, steve.sender());
			assertEquals(List.of(name + ".java: a Java class can't have this name. Name the file after its class, like MyScript.java.",
					name + " didn't load (1 error)."), steve.messages().subList(steve.messages().size() - 2, steve.messages().size()));
		}
	}

	@Test
	void needsExactlyOneScriptClass() throws IOException {
		write("None.java", "public class None { }");
		manager.reload("None", steve.sender());
		assertEquals("None.java: it has no class that extends Script.", steve.messages().getFirst());

		write("Two.java", script("Two", "") + "class Other extends Script { public void load() {} }");
		manager.reload("Two", steve.sender());
		assertEquals("Two.java: it has more than one class that extends Script: Other, Two.", steve.messages().get(2));

		write("Base.java", "abstract class Shared extends Script { public void load() { log(\"shared\"); } } class Base extends Shared {}");
		manager.reload("Base", steve.sender());
		assertEquals("[Base] shared", platform.logged().getLast());
	}

	@Test
	void unreadableFilesAreExplained() throws IOException {
		Files.write(folder.resolve("Accent.java"), "// é\npublic class Accent {}".getBytes(StandardCharsets.ISO_8859_1));
		manager.reload("Accent", steve.sender());
		assertEquals("Accent.java: it isn't saved as UTF-8 text.", steve.messages().getFirst());
	}

	@Test
	void anUnexpectedProblemDoesntBlockTheNextReload() throws IOException {
		// This one doesn't know the class Script, like when a script needs a plugin that's gone.
		manager = manager(folder, new ClassLoader(null) {});
		write("A.java", says("A", ""));
		manager.reload("A", steve.sender());
		List<String> problem = List.of("A.java: it can't be compiled: java.lang.NoClassDefFoundError: dev/scriptjava/Script", "A didn't load (1 error).");
		assertEquals(problem, steve.messages());
		manager.reload("A", steve.sender());
		assertEquals(problem, steve.messages().subList(2, 4));
	}

	@Test
	void aReloadThatBreaksOffDoesntBlockTheNextOne() throws IOException {
		write("A.java", says("A", ""));
		CommandSender gone = (CommandSender) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {CommandSender.class},
				(proxy, method, args) -> {
					throw new IllegalStateException("gone");
				});
		assertThrows(IllegalStateException.class, () -> manager.reload("A", gone));
		manager.reload("A", steve.sender());
		assertMessage("Reloaded A in \\d+ ms\\.");
	}

	@Test
	void goodNewsIsGreenAndBadNewsIsRed() throws IOException {
		write("A.java", says("A", ""));
		manager.reload("A", steve.sender());
		manager.reload("B", steve.sender());
		assertEquals(List.of(NamedTextColor.GREEN, NamedTextColor.RED), steve.received.stream().map(Component::color).toList());
	}

	@Test
	void namesThatOnlyDifferInCaseNeedTheExactOne() throws IOException {
		// On Windows a folder can't have both files, but a zip can.
		try (FileSystem zip = FileSystems.newFileSystem(folder.resolve("scripts.zip"), Map.of("create", "true"))) {
			manager = manager(zip.getPath("/"), getClass().getClassLoader());
			Files.writeString(zip.getPath("/Shop.java"), says("Shop", "upper"));
			Files.writeString(zip.getPath("/shop.java"), says("shop", "lower"));
			manager.reload("shop", steve.sender());
			assertMessage("Reloaded shop in \\d+ ms\\.");
			manager.reload("SHOP", steve.sender());
			assertEquals("SHOP could mean Shop or shop. Use the full name.", steve.messages().getLast());
		}
	}

	@Test
	void unknownNamesAreReported() {
		manager.reload("Nope", steve.sender());
		manager.disable("Nope", steve.sender());
		manager.enable("Nope", steve.sender());
		assertEquals(List.of("There's no script called Nope.", "There's no script called Nope.", "There's no script called Nope."),
				steve.messages());
	}

	@Test
	void onlyOneReloadAtATime() throws IOException {
		write("A.java", script("A", "on(TestEvent.class, event -> {});"));
		write("-B.java", says("B", "b"));
		manager.loadAll();
		platform.deferAsync = true;
		manager.reload("A", steve.sender());
		assertEquals(List.of(), steve.messages());
		manager.reload("A", steve.sender());
		manager.reloadAll(steve.sender());
		manager.disable("A", steve.sender());
		manager.enable("B", steve.sender());
		assertEquals(4, steve.messages().stream().filter("A reload is already running."::equals).count());
		assertTrue(Files.exists(folder.resolve("A.java")) && Files.exists(folder.resolve("-B.java")));
		platform.finishAsync();
		assertMessage("Reloaded A in \\d+ ms\\.");
		assertEquals(1, platform.listeners.size());
		manager.reload("A", steve.sender());
		platform.finishAsync();
		assertMessage("Reloaded A in \\d+ ms\\.");
		assertEquals(6, steve.messages().size());
	}

	@Test
	void statusTellsWhatRuns() throws IOException {
		write("Good.java", says("Good", ""));
		write("Bad.java", "class Bad extends Script {}");
		write("Stale.java", says("Stale", ""));
		write("-Off.java", "");
		manager.loadAll();
		write("New.java", says("New", ""));
		write("Stale.java", script("Stale", "oops"));
		manager.reload("Stale", null);
		List<ScriptStatus> status = manager.status();
		assertEquals(List.of("Bad FAILED", "Good LOADED", "New NEW", "Off DISABLED", "Stale FAILED"),
				status.stream().map(script -> script.name() + " " + script.state()).toList());
		assertEquals("Bad.java line 1: Bad is not abstract and does not override abstract method load() in Script", status.get(0).detail());
		assertTrue(status.get(4).detail().endsWith("(the old version is running)"), status.get(4).detail());

		write("Stale.java", says("Stale", ""));
		write("Bad.java", says("Bad", ""));
		manager.reloadAll(null);
		assertEquals(4, manager.status().stream().filter(script -> script.state() == State.LOADED).count());
	}

	@Test
	void anOldProblemGoesAwayWithItsFile() throws IOException {
		for (String name : List.of("Deleted", "Disabled", "Dropped")) write(name + ".java", says(name, ""));
		manager.loadAll();
		for (String name : List.of("Deleted", "Disabled", "Dropped")) write(name + ".java", "class");
		manager.reloadAll(null);
		assertEquals(List.of(State.FAILED, State.FAILED, State.FAILED), manager.status().stream().map(ScriptStatus::state).toList());

		// Reloading everything goes first, because it would hide it when the other two don't forget.
		Files.delete(folder.resolve("Dropped.java"));
		manager.reloadAll(null);
		Files.delete(folder.resolve("Deleted.java"));
		manager.reload("Deleted", null);
		manager.disable("Disabled", null);

		// Now someone puts good versions back by hand.
		Files.delete(folder.resolve("-Disabled.java"));
		for (String name : List.of("Deleted", "Disabled", "Dropped")) write(name + ".java", says(name, ""));
		assertEquals(List.of(State.NEW, State.NEW, State.NEW), manager.status().stream().map(ScriptStatus::state).toList());
	}

	@Test
	void aReloadShowsRuntimeErrorsAgain() throws IOException {
		write("Fails.java", script("Fails", "on(TestEvent.class, event -> { throw new IllegalStateException(\"x\"); });"));
		manager.loadAll();
		platform.fire(new TestEvent(""));
		platform.fire(new TestEvent(""));
		assertEquals(1, platform.adminMessages.size());
		manager.reload("Fails", null);
		platform.fire(new TestEvent(""));
		assertEquals(2, platform.adminMessages.size());
	}

	@Test
	void unloadAllCleansUp() throws IOException {
		write("A.java", script("A", "on(TestEvent.class, event -> {}); command(\"a\", (sender, args) -> {}); every(1, () -> {});"));
		write("B.java", "class B extends Script { public void load() {} public void unload() { log(\"bye\"); } }");
		write("C.java", "class C extends Script { public void load() {} public void unload() { log(\"bye\"); } }");
		manager.loadAll();
		assertEquals(Level.INFO, platform.logs.getLast().level());
		manager.unloadAll();
		assertEquals(List.of(), platform.listeners);
		assertEquals(List.of(), platform.commands);
		// The one that loaded last goes first.
		assertEquals(List.of("[C] bye", "[B] bye"), platform.logged().subList(1, 3));
		platform.tick(1);
		assertEquals(List.of(), platform.tasks);
		assertFalse(manager.isLoaded("A") || manager.isLoaded("B"));
	}

	private void write(String path, String text) throws IOException {
		Path file = folder.resolve(path);
		Files.createDirectories(file.getParent());
		Files.writeString(file, text);
	}

	private void assertMessage(String pattern) {
		String last = steve.messages().getLast();
		assertTrue(last.matches(pattern), last);
	}

	private static String says(String name, String text) {
		return script(name, "log(\"" + text + "\");");
	}

	/** A script whose load() starts on line 3. */
	private static String script(String name, String load) {
		return "public class " + name + " extends Script {\n\tpublic void load() {\n\t\t" + load + "\n\t}\n}\n";
	}
}
