package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ReloadOnSaveTest extends ScriptFolderTest {
	private long clock = 1_000_000;

	@Test
	void savingIsEnough() throws IOException {
		save("A.java", says("A", "old"));
		save("B.java", says("B", "b"));
		manager.loadAll();
		lookTwice();
		forgetMessages();
		save("A.java", says("A", "new"));
		manager.lookForChanges();
		assertEquals(List.of(), platform.logged());
		manager.lookForChanges();
		assertEquals("[A] new", platform.logged().getFirst());
		assertSays("Reloaded A in \\d+ ms\\.");
		assertEquals(platform.logged().getLast(), platform.adminMessages.getLast());
		forgetMessages();
		lookTwice();
		assertEquals(List.of(), platform.logged());
	}

	@Test
	void newFilesLoadAndDeletedOnesGo() throws IOException {
		manager.loadAll();
		save("games/New.java", script("New", "on(TestEvent.class, event -> {});"));
		lookTwice();
		assertSays("Loaded games/New in \\d+ ms\\.");
		Files.delete(folder.resolve("games/New.java"));
		lookTwice();
		assertSays("New\\.java is gone, so games/New was unloaded\\.");
		assertEquals(List.of(), platform.listeners);
		forgetMessages();
		lookTwice();
		assertEquals(List.of(), platform.logged());
	}

	@Test
	void aDashTurnsAScriptOff() throws IOException {
		save("A.java", says("A", "a"));
		manager.loadAll();
		Files.move(folder.resolve("A.java"), folder.resolve("-A.java"));
		lookTwice();
		assertSays("Disabled A\\.");
		assertFalse(manager.isLoaded("A"));
		Files.move(folder.resolve("-A.java"), folder.resolve("A.java"));
		lookTwice();
		assertSays("Loaded A in \\d+ ms\\.");

		// The command already said so.
		manager.disable("A", steve.sender());
		forgetMessages();
		lookTwice();
		assertEquals(List.of(), platform.adminMessages);
	}

	@Test
	void waitsUntilAFileIsDone() throws IOException {
		save("A.java", says("A", "old"));
		manager.loadAll();
		forgetMessages();
		save("A.java", "public class A");
		manager.lookForChanges();
		save("A.java", "public class A extends Script {");
		manager.lookForChanges();
		save("A.java", says("A", "new"));
		manager.lookForChanges();
		assertEquals(List.of(), platform.logged());
		manager.lookForChanges();
		assertEquals("[A] new", platform.logged().getFirst());
	}

	@Test
	void changesGoTogether() throws IOException {
		for (String name : List.of("A", "B", "C")) save(name + ".java", says(name, "old"));
		manager.loadAll();
		forgetMessages();
		save("A.java", says("A", "new"));
		save("D.java", says("D", "new"));
		Files.delete(folder.resolve("C.java"));
		lookTwice();
		assertEquals(List.of("C.java is gone, so C was unloaded.", "[A] new", "[D] new"), platform.logged().subList(0, 3));
		assertSays("Reloaded 2 scripts in \\d+ ms\\.");
		assertEquals(4, platform.logs.size());
	}

	@Test
	void mistakesAreReportedOnce() throws IOException {
		save("A.java", says("A", "old"));
		manager.loadAll();
		forgetMessages();
		save("A.java", script("A", "lgo(1);"));
		lookTwice();
		List<String> said = List.of("A.java line 3: cannot find symbol: method lgo(int)", "  lgo(1);",
				"A didn't reload (1 error); the old version is still running.");
		assertEquals(said, platform.adminMessages);
		assertEquals(List.of(said.getFirst(), "    lgo(1);", "    ^", said.getLast()), platform.logged());
		lookTwice();
		assertEquals(said, platform.adminMessages);
		save("A.java", says("A", "new"));
		lookTwice();
		assertSays("Reloaded A in \\d+ ms\\.");

		save("not-a-class.java", "x");
		lookTwice();
		assertSays("not-a-class didn't load \\(1 error\\)\\.");
		forgetMessages();
		lookTwice();
		assertEquals(List.of(), platform.logged());
	}

	@Test
	void sharedCodeCountsToo() throws IOException {
		saveShared("Counter.java", "class Counter { static int next() { return 1; } }");
		save("Uses.java", script("Uses", "log(Counter.next());"));
		save("Alone.java", says("Alone", "alone"));
		manager.loadAll();
		forgetMessages();
		saveShared("Counter.java", "class Counter { static int next() { return 2; } }");
		lookTwice();
		assertEquals("[Uses] 2", platform.logged().getFirst());
		assertSays("Reloaded the shared code and 1 script in \\d+ ms\\.");

		saveShared("Counter.java", "class Counter { static int next() { return 3; } }");
		save("Alone.java", says("Alone", "saved"));
		lookTwice();
		assertSays("Reloaded the shared code and 2 scripts in \\d+ ms\\.");

		Files.delete(sharedFolder.resolve("Counter.java"));
		lookTwice();
		assertSays("Reloaded the shared code and 0 scripts in \\d+ ms\\. 1 failed: Uses\\.");
		forgetMessages();
		lookTwice();
		assertEquals(List.of(), platform.logged());
	}

	@Test
	void aReloadByHandCounts() throws IOException {
		save("A.java", says("A", "old"));
		manager.loadAll();
		save("A.java", says("A", "new"));
		manager.lookForChanges();
		manager.reload("A", steve.sender());
		forgetMessages();
		lookTwice();
		assertEquals(List.of(), platform.logged());
	}

	@Test
	void settingsCountToo() throws IOException {
		save("games/A.java", script("A", "log(setting(\"goal\", 10, \"Points\"));"));
		save("B.java", script("B", "log(setting(\"goal\", 1));"));
		manager.loadAll();
		assertEquals("""
				# The settings of games/A.java. When you save this file, the script loads again.

				# Points
				goal: 10
				""", Files.readString(settingsFolder.resolve("games/A.yml")));
		forgetMessages();
		lookTwice();
		assertEquals(List.of(), platform.logged());

		saveSettings("games/A.yml", "goal: 20");
		lookTwice();
		assertEquals("[games/A] 20", platform.logged().getFirst());
		assertSays("Reloaded games/A in \\d+ ms\\.");
		forgetMessages();
		lookTwice();
		assertEquals(List.of(), platform.logged());

		Files.delete(settingsFolder.resolve("games/A.yml"));
		lookTwice();
		assertEquals("[games/A] 10", platform.logged().getFirst());
		assertTrue(Files.exists(settingsFolder.resolve("games/A.yml")));

		// Together it's still only once.
		forgetMessages();
		save("games/A.java", script("A", "log(\"new \" + setting(\"goal\", 10));"));
		saveSettings("games/A.yml", "goal: 30");
		saveSettings("B.yml", "goal: 2");
		lookTwice();
		assertEquals(List.of("[B] 2", "[games/A] new 30"), platform.logged().subList(0, 2));
		assertSays("Reloaded 2 scripts in \\d+ ms\\.");
		assertEquals(3, platform.logs.size());
	}

	@Test
	void wrongSettingsKeepTheOldOnes() throws IOException {
		save("A.java", script("A", "log(setting(\"goal\", 10));"));
		manager.loadAll();
		saveSettings("A.yml", "goal: 20");
		lookTwice();
		forgetMessages();
		saveSettings("A.yml", "goal: many");
		lookTwice();
		assertEquals(List.of("Error in A.java line 3 (load): IllegalStateException: 'goal' in settings/A.yml is \"many\", and that isn't a number.",
				"[A] 20", "A failed to load; the old version was loaded again."), platform.logged());
		assertEquals("goal: many", Files.readString(settingsFolder.resolve("A.yml")));
		saveSettings("A.yml", "goal: [");
		lookTwice();
		assertEquals("[A] 20", platform.logged().get(platform.logged().size() - 2));
		saveSettings("A.yml", "goal: 30");
		lookTwice();
		assertEquals("[A] 30", platform.logged().get(platform.logged().size() - 2));
		assertSays("Reloaded A in \\d+ ms\\.");
	}

	@Test
	void theSettingsOfDisabledScriptsWait() throws IOException {
		save("A.java", script("A", "log(setting(\"goal\", 10));"));
		manager.loadAll();
		manager.disable("A", steve.sender());
		forgetMessages();
		saveSettings("A.yml", "goal: 20");
		lookTwice();
		assertEquals(List.of(), platform.logged());
		manager.enable("A", steve.sender());
		assertEquals(List.of("[A] 20"), platform.logged());
		lookTwice();
		assertEquals(List.of("[A] 20"), platform.logged());
	}

	@Test
	void anEmptyFileIsntReady() throws IOException {
		manager.loadAll();
		forgetMessages();
		save("New.java", "");
		lookTwice();
		assertEquals(List.of(), platform.logged());
		save("New.java", says("New", "hi"));
		lookTwice();
		assertSays("Loaded New in \\d+ ms\\.");
	}

	@Test
	void waitsForAReloadThatRuns() throws IOException {
		save("A.java", says("A", "old"));
		save("B.java", says("B", "old"));
		manager.loadAll();
		platform.deferAsync = true;
		manager.reload("B", steve.sender());
		save("A.java", says("A", "new"));
		lookTwice();
		platform.finishAsync();
		assertTrue(platform.logged().stream().noneMatch("[A] new"::equals), platform.logged().toString());
		manager.lookForChanges();
		platform.finishAsync();
		assertTrue(platform.logged().contains("[A] new"), platform.logged().toString());
	}

	@Test
	void aFolderItCantReadIsReportedOnce() throws IOException {
		FileSystem zip = FileSystems.newFileSystem(folder.resolve("scripts.zip"), Map.of("create", "true"));
		manager = manager(zip.getPath("/"), getClass().getClassLoader());
		zip.close();
		lookTwice();
		lookTwice();
		assertEquals(List.of("Can't look for changed scripts: java.nio.file.ClosedFileSystemException"), platform.logged());
	}

	private void lookTwice() {
		manager.lookForChanges();
		manager.lookForChanges();
	}

	private void forgetMessages() {
		platform.logs.clear();
		platform.adminMessages.clear();
	}

	private void assertSays(String pattern) {
		String last = platform.adminMessages.getLast();
		assertTrue(last.matches(pattern), last);
	}

	private void save(String path, String text) throws IOException {
		write(path, text);
		touch(folder.resolve(path));
	}

	private void saveShared(String path, String text) throws IOException {
		share(path, text);
		touch(sharedFolder.resolve(path));
	}

	private void saveSettings(String path, String text) throws IOException {
		Files.writeString(settingsFolder.resolve(path), text);
		touch(settingsFolder.resolve(path));
	}

	/** Tests are so fast that two versions could have the same time. */
	private void touch(Path file) throws IOException {
		Files.setLastModifiedTime(file, FileTime.fromMillis(clock += 1000));
	}
}
