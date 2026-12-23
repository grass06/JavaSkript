package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.ScriptStatus.State;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;

class SharedCodeTest extends ScriptFolderTest {
	private static final String COUNTER = "class Counter { private static int count; static int next() { return ++count; } }";

	@Test
	void scriptsShareWhatItRemembers() throws IOException {
		share("Counter.java", COUNTER);
		write("A.java", script("A", "log(Counter.next());"));
		write("B.java", script("B", "log(Counter.next());"));
		manager.loadAll();
		assertEquals(List.of("[A] 1", "[B] 2"), platform.logged().subList(0, 2));
		assertTrue(platform.logged().getLast().matches("Loaded 2 scripts in \\d+ ms\\."), platform.logged().getLast());
		manager.reload("A", steve.sender());
		assertMessage("Reloaded A in \\d+ ms\\.");
		assertEquals("[A] 3", platform.logged().getLast());
	}

	@Test
	void theScriptsThatUseItComeAlong() throws IOException {
		share("Counter.java", COUNTER);
		write("Alone.java", says("Alone", "alone"));
		write("Asked.java", says("Asked", "asked"));
		write("Uses.java", script("Uses", "log(Counter.next());"));
		manager.loadAll();
		platform.logs.clear();
		share("Counter.java", COUNTER.replace("++count", "count -= 10"));
		manager.reload("Asked", steve.sender());
		assertEquals(List.of("[Asked] asked", "[Uses] -10"), platform.logged());
		assertMessage("Reloaded the shared code and 2 scripts in \\d+ ms\\.");
	}

	@Test
	void aMistakeKeepsTheOldVersion() throws IOException {
		share("Counter.java", COUNTER);
		write("Uses.java", script("Uses", "log(Counter.next());"));
		manager.loadAll();
		share("Counter.java", "class Counter {\n\tint a = \"b\";\n}");
		manager.reload("Uses", steve.sender());
		assertEquals(List.of("shared/Counter.java line 2: incompatible types: String cannot be converted to int", "  int a = \"b\";",
				"The shared code didn't reload (1 error); the old version is still used."), steve.messages().subList(0, 3));
		assertMessage("Reloaded Uses in \\d+ ms\\.");
		assertEquals("[Uses] 2", platform.logged().getLast());
		assertEquals(new ScriptStatus("shared", State.FAILED,
				"shared/Counter.java line 2: incompatible types: String cannot be converted to int (the old version is used)"),
				manager.status().getLast());

		share("Counter.java", COUNTER);
		manager.reload("Uses", steve.sender());
		assertMessage("Reloaded Uses in \\d+ ms\\.");
		assertEquals("[Uses] 3", platform.logged().getLast());
		assertTrue(manager.status().stream().noneMatch(status -> status.state() == State.FAILED));
	}

	@Test
	void withAMistakeAtTheStartOnlyTheOthersLoad() throws IOException {
		share("Counter.java", "class Counter {");
		write("Good.java", says("Good", "fine"));
		write("Uses.java", script("Uses", "log(Counter.next());"));
		manager.loadAll();
		List<String> logged = platform.logged();
		assertEquals("shared/Counter.java line 1: reached end of file while parsing", logged.getFirst());
		assertTrue(logged.contains("The shared code didn't load (1 error)."), logged.toString());
		assertTrue(logged.contains("Uses.java line 3: cannot find symbol: variable Counter"), logged.toString());
		assertTrue(logged.getLast().matches("Loaded 1 script in \\d+ ms\\. 1 failed: Uses\\."), logged.getLast());

		share("Counter.java", COUNTER);
		manager.reload("Good", steve.sender());
		assertMessage("Reloaded the shared code and 2 scripts in \\d+ ms\\.");
		assertTrue(manager.isLoaded("Uses"));
	}

	@Test
	void scriptsThatFailedGetAnotherTry() throws IOException {
		share("Counter.java", COUNTER);
		write("Broken.java", script("Broken", "nonsense();"));
		write("Crashes.java", script("Crashes", "log(\"crashing\"); throw new IllegalStateException(\"x\");"));
		write("Uses.java", script("Uses", "log(Counter.next());"));
		write("Waits.java", script("Waits", "log(Counter.reset());"));
		write("Unlucky.java", script("Unlucky", "if (Counter.next() < 5) throw new IllegalStateException(\"too low\");"));
		manager.loadAll();
		assertFalse(manager.isLoaded("Waits") || manager.isLoaded("Unlucky"));
		platform.logs.clear();
		share("Counter.java", COUNTER.replace("static int next", "static int reset() { return count = 10; } static int next"));
		manager.reload("Uses", steve.sender());
		// The two that have nothing to do with it aren't mentioned again.
		String unlucky = "Error in Unlucky.java line 3 (load): IllegalStateException: too low";
		assertEquals(unlucky, steve.messages().getFirst());
		assertEquals(2, steve.messages().size());
		assertMessage("Reloaded the shared code and 2 scripts in \\d+ ms\\. 1 failed: Unlucky\\.");
		assertEquals(List.of(unlucky, "[Uses] 2", "[Waits] 10"), platform.logged());
		assertEquals(List.of("Broken", "Crashes", "Unlucky"),
				manager.status().stream().filter(status -> status.state() == State.FAILED).map(ScriptStatus::name).toList());
	}

	@Test
	void reloadingAllStartsOver() throws IOException {
		share("Counter.java", COUNTER);
		write("Uses.java", script("Uses", "log(Counter.next());"));
		manager.loadAll();
		platform.logs.clear();
		manager.reloadAll(steve.sender());
		assertEquals(List.of("[Uses] 1"), platform.logged());
		assertMessage("Reloaded 1 script in \\d+ ms\\.");
	}

	@Test
	void aScriptThatDoesntFitTheNewOneKeepsTheOldOne() throws IOException {
		share("Counter.java", COUNTER);
		for (String name : List.of("Moves", "Stays")) write(name + ".java", script(name, "on(TestEvent.class, event -> log(Counter.next()));"));
		manager.loadAll();
		platform.fire(new TestEvent(""));
		platform.logs.clear();

		share("Counter.java", COUNTER.replace("next", "up"));
		write("Moves.java", script("Moves", "on(TestEvent.class, event -> log(Counter.up()));"));
		manager.reload("Moves", steve.sender());
		assertMessage("Reloaded the shared code and 1 script in \\d+ ms\\. 1 failed: Stays\\.");
		platform.logs.clear();
		platform.fire(new TestEvent(""));
		assertEquals(List.of("[Stays] 3", "[Moves] 1"), platform.logged());

		write("Stays.java", script("Stays", "on(TestEvent.class, event -> log(Counter.up()));"));
		manager.reload("Stays", steve.sender());
		platform.logs.clear();
		platform.fire(new TestEvent(""));
		assertEquals(List.of("[Moves] 2", "[Stays] 3"), platform.logged());
	}

	@Test
	void anOldVersionThatComesBackHasTheOldOne() throws IOException {
		share("Counter.java", COUNTER);
		write("Uses.java", script("Uses", "on(TestEvent.class, event -> log(Counter.next()));"));
		manager.loadAll();
		platform.fire(new TestEvent(""));
		share("Counter.java", "class Counter { static int next() { throw new IllegalStateException(\"new\"); } }");
		write("Uses.java", script("Uses", "Counter.next();"));
		manager.reload("Uses", steve.sender());
		assertEquals("Error in shared/Counter.java line 1, called by Uses.java line 3 (load): IllegalStateException: new", steve.messages().getFirst());
		platform.fire(new TestEvent(""));
		assertEquals("[Uses] 2", platform.logged().getLast());
	}

	@Test
	void itsFilesCanBeReloadedByName() throws IOException {
		share("games/Counter.java", COUNTER);
		write("Uses.java", script("Uses", "log(Counter.next());"));
		manager.loadAll();
		for (String name : List.of("shared/games/Counter", "SHARED/games/counter.java", "games/Counter", "counter")) {
			manager.reload(name, steve.sender());
			assertMessage("Reloaded the shared code and 1 script in \\d+ ms\\.");
			assertEquals("[Uses] 1", platform.logged().getLast());
		}
		Files.delete(folder.resolve("Uses.java"));
		manager.reload("Uses", steve.sender());
		manager.reload("Counter", steve.sender());
		assertMessage("Reloaded the shared code in \\d+ ms\\.");

		write("Counter.java", says("Counter", "I'm a script"));
		manager.reload("Counter", steve.sender());
		assertMessage("Loaded Counter in \\d+ ms\\.");
		manager.reload("Nope", steve.sender());
		assertEquals("There's no script called Nope.", steve.messages().getLast());
	}

	@Test
	void statusHasItToo() throws IOException {
		share("Counter.java", COUNTER);
		share("games/Arena.java", "class Arena {}");
		share("-Old.java", "class Old {");
		write("Uses.java", script("Uses", "log(Counter.next());"));
		manager.loadAll();
		assertEquals(List.of("Uses LOADED", "Counter SHARED", "games/Arena SHARED"),
				manager.status().stream().map(status -> status.name() + " " + status.state()).toList());
	}

	@Test
	void scriptsDontBelongThere() throws IOException {
		share("Welcome.java", says("Welcome", "hi"));
		manager.loadAll();
		assertEquals("shared/Welcome.java: this is a script, so it has to be in the scripts folder. A class that scripts extend has to be abstract.",
				platform.logged().getFirst());
		share("Welcome.java", "abstract class Minigame extends Script { public void load() { log(\"started\"); } }");
		write("Parkour.java", "class Parkour extends Minigame {}");
		manager.reload("Parkour", steve.sender());
		assertEquals("[Parkour] started", platform.logged().getLast());
	}

	@Test
	void unreadableFilesAreExplained() throws IOException {
		Files.write(sharedFolder.resolve("Accent.java"), "// \u00e9\nclass Accent {}".getBytes(StandardCharsets.ISO_8859_1));
		write("A.java", says("A", "a"));
		manager.reload("A", steve.sender());
		assertEquals(List.of("shared/Accent.java: it isn't saved as UTF-8 text.", "The shared code didn't load (1 error)."), steve.messages().subList(0, 2));
		assertMessage("Loaded A in \\d+ ms\\.");
	}

	@Test
	void errorsNameBothFiles() throws IOException {
		share("Counter.java", "class Counter {\n\tstatic void next() {\n\t\tthrow new IllegalStateException(\"full\");\n\t}\n}");
		write("Uses.java", script("Uses", "on(TestEvent.class, event -> Counter.next());"));
		manager.loadAll();
		platform.fire(new TestEvent(""));
		assertEquals("Error in shared/Counter.java line 3, called by Uses.java line 3 (TestEvent): IllegalStateException: full",
				platform.adminMessages.getLast());
	}

	@Test
	void usingAnotherScriptIsExplained() throws IOException {
		write("Shop.java", says("Shop", ""));
		write("Arena.java", script("Arena", "Shop.open();\n Shop shop = null;\n Nope.open();"));
		manager.reload("Arena", steve.sender());
		String hint = ". That's a script, and other files can only use what's in the shared folder.";
		assertEquals(List.of("Arena.java line 3: cannot find symbol: variable Shop" + hint, "Arena.java line 4: cannot find symbol: class Shop" + hint,
				"Arena.java line 5: cannot find symbol: variable Nope"),
				steve.messages().stream().filter(message -> message.startsWith("Arena.java")).toList());
	}
}
