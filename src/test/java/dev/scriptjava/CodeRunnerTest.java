package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Test;

class CodeRunnerTest extends ScriptFolderTest {
	@Test
	void aValueIsShown() {
		assertEquals(List.of("= 3"), run("1 + 2"));
		assertEquals(List.of("= 0"), run("List.of().size();"));
		assertEquals(List.of("= null"), run("null"));
		assertEquals(List.of("= [a, b]"), run("\"a b\".split(\" \")"));
		assertEquals(List.of("= [1, 2]"), run("new int[] {1, 2}"));
		assertEquals(List.of("= [STONE, DIRT]"), run("List.of(Material.STONE, Material.DIRT)"));
		assertEquals(List.of("= 2"), run("1 + 1 // two"));
		assertEquals(List.of("= hi"), run("text(\"<red>hi\")"));
		assertEquals(NamedTextColor.RED, steve.received.getLast().children().getFirst().color());
	}

	@Test
	void aLongValueIsCut() {
		String said = run("\"abc\".repeat(1000)").getFirst();
		assertEquals("= " + "abc".repeat(333) + "a...", said);
	}

	@Test
	void statementsJustRun() {
		assertEquals(List.of("Done."), run("log(\"hi\")"));
		assertEquals(List.of("Done."), run("int a = 2; int b = 3; log(a * b);"));
		assertEquals(List.of("Done."), run("for (int i = 0; i < 2; i++) log(i)"));
		assertEquals(List.of("Done."), run("if (List.of().isEmpty()) return; log(\"never\");"));
		assertEquals(List.of("Done."), run("class Bag { int size = 7; } log(new Bag().size); // seven"));
		assertEquals(List.of("[run] hi", "[run] 6", "[run] 0", "[run] 1", "[run] 7"), platform.logged());
		assertEquals(List.of("= 8"), run("int a = 4; return a * 2;"));
		assertEquals(List.of("= 7"), run("return 7; // seven"));
		assertEquals(List.of("Done."), run("if (!List.of().isEmpty()) return 1;"));
	}

	@Test
	void statementsCanEndWithAValue() {
		assertEquals(List.of("= 6"), run("int a = 5; a + 1"));
		assertEquals(List.of("= 5"), run("int a = 5; a;"));
		assertEquals(List.of("= a; b"), run("log(1); \"a; b\" // c;"));
		assertEquals(List.of("= [2, 4]"), run("var all = List.of(1, 2); all.stream().map(i -> { int j = i; return j * 2; }).toList()"));
	}

	@Test
	void itKnowsWhoTypedIt() {
		assertEquals(List.of("= Steve"), run("player.getName()"));
		assertEquals(List.of("= true"), run("sender == player"));
		FakeSender console = FakeSender.console();
		manager.run("sender.getName() + \" \" + player", console.sender());
		assertEquals(List.of("= CONSOLE null"), console.messages());
	}

	@Test
	void mistakesAreExplained() {
		assertEquals(List.of("/script run: cannot find symbol: method brodcast(String)", "  brodcast(\"Hi\")"), run("brodcast(\"Hi\")"));
		assertEquals("brodcast(\"Hi\")", FakeSender.plain(steve.received.getLast().children().getFirst()));
		assertEquals(List.of("/script run: cannot find symbol: variable x", "  1 + x"), run("1 + x"));
		assertEquals("x", FakeSender.plain(steve.received.getLast().children().getFirst()));
		assertEquals(List.of("/script run: incompatible types: String cannot be converted to int", "  int a = \"b\";"), run("int a = \"b\";"));
		assertEquals("\"b\";", FakeSender.plain(steve.received.getLast().children().getFirst()));
		assertEquals(List.of("/script run: ')' or ',' expected", "  log(\"hi\" <--"), run("log(\"hi\""));
		assertEquals(List.of("/script run: reached end of file while parsing", "  if (true) { <--"), run("if (true) {"));
		assertEquals(List.of("/script run: cannot find symbol: variable b", "  int a = 5; b + 1"), run("int a = 5; b + 1"));
		assertEquals("b + 1", FakeSender.plain(steve.received.getLast().children().getFirst()));
		assertEquals(List.of("/script run: not a statement", "  1; 2"), run("1; 2"));
		assertEquals(List.of("/script run: cannot find symbol: method brodcast(String)", "  if (players().isEmpty()) return; brodcast(\"Hi\");"),
				run("if (players().isEmpty()) return; brodcast(\"Hi\");"));
	}

	/** The others are often about the same mistake. */
	@Test
	void onlyTheFirstMistakeIsShown() {
		assertEquals(List.of("/script run: unclosed character literal", "  broadcast('Hi')"), run("broadcast('Hi')"));
		assertEquals(List.of("/script run: cannot find symbol: variable a", "  if (a) b();"), run("if (a) b();"));
	}

	@Test
	void aScriptIsNoClassToUse() throws IOException {
		write("Shop.java", says("Shop", "open"));
		assertEquals("/script run: cannot find symbol: variable Shop. That's a script, and other code can only use what's in the shared folder.",
				run("Shop.open()").getFirst());
	}

	@Test
	void whatItStartsHasNoValueToShow() {
		assertEquals(List.of("Done."), run("every(1, () -> {})"));
		assertEquals(List.of("Done."), run("command(\"typed\", (sender, args) -> {})"));
		assertEquals(List.of("Done."), run("menu(\"Shop\", 1)"));
		assertEquals(List.of("Done."), run("form(\"Report\")"));
		assertEquals(List.of("= null"), run("(Object) null"));
	}

	@Test
	void errorsAreExplained() {
		assertEquals(List.of("Error in /script run: ArithmeticException: / by zero"), run("int zero = 0; log(1 / zero);"));
		assertEquals(platform.logged(), steve.messages());
		assertEquals(List.of("Error in /script run: IllegalStateException: full"), run("new Object() { public String toString() { throw new IllegalStateException(\"full\"); } }"));
		run("every(1, () -> { throw new IllegalStateException(\"tick\"); })");
		platform.tick(1);
		assertEquals(List.of("Error in /script run (every): IllegalStateException: tick"), platform.adminMessages);
	}

	@Test
	void whatItStartedStopsAtTheNextOne() {
		run("every(1, () -> log(\"tick\")); command(\"typed\", (sender, args) -> log(\"used\")); on(TestEvent.class, event -> log(\"heard\"));");
		platform.tick(1);
		platform.fire(new TestEvent(""));
		platform.type("typed", steve);
		assertEquals(List.of("[run] tick", "[run] heard", "[run] used"), platform.logged());
		run("1");
		assertNothingRuns();

		// The command itself comes a tick later.
		run("command(\"typed\", (sender, args) -> {})");
		platform.tick(1);
		assertEquals(1, platform.commands.size());
		assertEquals(List.of("Stopped what the last code started. Use /script run <code> to run something."), run(""));
		assertNothingRuns();
		assertEquals(List.of("Use /script run <code>, for example /script run players().size()"), run(" "));
	}

	@Test
	void codeRunsInTheOrderItWasTyped() {
		platform.deferAsync = true;
		for (String code : List.of("log(1)", "nonsense", "log(2); log(3)", "log(4)")) manager.run(code, steve.sender());
		platform.finishNewestAsyncFirst();
		assertEquals(List.of("[run] 1", "[run] 2", "[run] 3", "[run] 4"), platform.logged().stream().filter(line -> line.startsWith("[")).toList());

		manager.run("on(TestEvent.class, event -> {})", steve.sender());
		manager.run("", steve.sender());
		platform.finishNewestAsyncFirst();
		assertTrue(steve.messages().getLast().startsWith("Stopped what the last code started."), steve.messages().toString());
		assertNothingRuns();
	}

	@Test
	void codeCanBeLong() {
		assertEquals(List.of("= 30000"), run("\"" + "ab\\n".repeat(10_000) + "\".length() // " + "c".repeat(30_000)));
	}

	@Test
	void aMistakeLetsTheLastOneGoOn() {
		run("on(TestEvent.class, event -> {})");
		run("nonsense");
		assertEquals(1, platform.listeners.size());
	}

	@Test
	void anErrorLeavesNothing() {
		run("on(TestEvent.class, event -> {}); every(1, () -> {}); throw new IllegalStateException(\"x\");");
		assertNothingRuns();
	}

	@Test
	void itStopsWithTheScripts() {
		run("on(TestEvent.class, event -> {})");
		manager.reloadAll(null);
		assertNothingRuns();
		run("on(TestEvent.class, event -> {})");
		manager.unloadAll();
		assertNothingRuns();
	}

	@Test
	void sharedCodeWorks() throws IOException {
		share("Counter.java", "class Counter {\n\tstatic int count = 5;\n\tstatic void fail() { throw new IllegalStateException(\"no\"); }\n}");
		manager.loadAll();
		assertEquals(List.of("= 6"), run("++Counter.count"));
		assertEquals(List.of("= 7"), run("++Counter.count"));
		assertEquals(List.of("Error in shared/Counter.java line 3, called by /script run: IllegalStateException: no"), run("Counter.fail()"));
	}

	private void assertNothingRuns() {
		platform.tick(1);
		assertEquals(List.of(), platform.listeners);
		assertEquals(List.of(), platform.commands);
		assertEquals(List.of(), platform.tasks);
	}

	/** What Steve hears when he runs this. */
	private List<String> run(String code) {
		steve.received.clear();
		manager.run(code, steve.sender());
		return steve.messages();
	}
}
