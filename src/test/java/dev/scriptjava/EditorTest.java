package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.internal.ScriptCompiler;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** /script edit: changing scripts in a window in the game. */
class EditorTest {
	private static final ScriptCompiler COMPILER = new ScriptCompiler(TestClasspath.paths());
	private static final String HELLO = """
			class Hello extends Script {
				public void load() {
					command("hello", (sender, args) -> send(sender, "Hi"));
				}
			}
			""";

	@TempDir
	private Path folder;
	private Path scripts;
	private Path shared;
	private final FakePlatform platform = new FakePlatform();
	private final FakeSender steve = FakeSender.player("Steve", "script.run");
	private ScriptManager manager;
	private AdminCommand command;

	@BeforeEach
	void setUp() throws IOException {
		scripts = Files.createDirectories(folder.resolve("scripts"));
		shared = Files.createDirectories(folder.resolve("shared"));
		Files.writeString(scripts.resolve("Hello.java"), HELLO);
		manager = new ScriptManager(scripts, shared, folder.resolve("settings"), COMPILER, platform, new ErrorReporter(platform, () -> 0),
				getClass().getClassLoader(), ScriptFolderTest.noLibraries(platform));
		Settings settings = new Settings(() -> YamlConfiguration.loadConfiguration(folder.resolve("config.yml").toFile()));
		command = new AdminCommand(manager, platform, settings, _ -> {}, folder);
		manager.loadAll();
	}

	@AfterEach
	void unload() {
		manager.unloadAll();
	}

	@AfterAll
	static void close() {
		COMPILER.close();
	}

	private void run(String... args) {
		assertTrue(command.onCommand(steve.sender(), null, "script", args));
	}

	private CodeWindow window() {
		return platform.windows.get(steve.player());
	}

	/** What it says above the code. */
	private List<String> above() {
		return window().lines().stream().map(FakeSender::plain).toList();
	}

	private List<String> buttons() {
		return List.copyOf(window().buttons().keySet());
	}

	private void press(String button, String code) {
		window().buttons().get(button).accept(code);
	}

	private void press(String button) {
		press(button, window().code());
	}

	private String file(String name) throws IOException {
		return Files.readString(folder.resolve(name));
	}

	@Test
	void savingLoadsTheScriptAgain() throws IOException {
		run("edit", "hello");
		assertEquals("Hello.java", window().title());
		assertEquals(HELLO.replace("\t", "    "), window().code());
		assertEquals(List.of(), above());
		assertEquals(List.of("Save", "Close"), buttons());

		press("Save", window().code().replace("Hi", "Bye"));
		assertNull(window());
		assertEquals(HELLO.replace("Hi", "Bye"), file("scripts/Hello.java"));
		assertTrue(steve.messages().getLast().matches("Reloaded Hello in \\d+ ms\\."), steve.messages().getLast());
		platform.type("hello", steve);
		assertEquals("Bye", steve.messages().getLast());
	}

	/** With what's wrong above it, and the line is one of the last ones that show. */
	@Test
	void comesBackWhenItHasAnError() throws IOException {
		run("edit", "Hello");
		String more = IntStream.range(0, 20).mapToObj(i -> "    void nothing" + i + "() {}\n").collect(Collectors.joining());
		String wrong = window().code().replace("\"Hi\")", "\"Hi\"").replaceFirst("}\n$", more + "}\n");
		press("Save", wrong);
		assertEquals(List.of("Hello.java line 3: ')' or ',' expected (the old version is running)"), above());
		assertEquals("Hello.java, lines 1 to 8 of 26", window().title());
		assertEquals(List.of("Save", "Lines 9 to 26", "Old versions", "Close"), buttons());
		assertTrue(window().code().endsWith("void nothing3() {}"), window().code());
		platform.type("hello", steve);
		assertEquals("Hi", steve.messages().getLast());

		// It's also there later, until it's right.
		press("Close");
		assertNull(window());
		run("edit", "Hello");
		assertEquals("Hello.java, lines 1 to 8 of 26", window().title());
		press("Save", window().code().replace("\"Hi\"", "\"Hi again\")"));
		assertNull(window());
		platform.type("hello", steve);
		assertEquals("Hi again", steve.messages().getLast());
		run("edit", "Hello");
		assertEquals(List.of(), above());
	}

	@Test
	void alsoComesBackWhenItDoesntLoad() {
		run("edit", "Hello");
		press("Save", window().code().replace("send(sender, \"Hi\"));", "{});\n        throw new IllegalStateException(\"no\");"));
		assertEquals(List.of("Error in Hello.java line 4 (load): IllegalStateException: no (the old version is running)"), above());
		assertNotNull(platform.command("hello"));
	}

	@Test
	void asksBeforeChangesAreGone() throws IOException {
		run("edit", "Hello");
		press("Close");
		assertNull(window());

		run("edit", "Hello");
		String changed = window().code().replace("Hi", "Bye");
		press("Close", changed);
		assertEquals("Save Hello?", window().title());
		assertNull(window().code());
		assertEquals(List.of("Save", "Don't save", "Back"), buttons());
		press("Back");
		assertEquals(changed, window().code());
		press("Close", changed);
		press("Don't save");
		assertNull(window());
		assertEquals(HELLO, file("scripts/Hello.java"));

		run("edit", "Hello");
		press("Close", changed);
		press("Save");
		assertNull(window());
		assertEquals(HELLO.replace("Hi", "Bye"), file("scripts/Hello.java"));
	}

	@Test
	void someoneElseCanChangeItMeanwhile() throws IOException {
		run("edit", "Hello");
		String mine = window().code().replace("Hi", "Mine");
		Files.writeString(scripts.resolve("Hello.java"), HELLO.replace("Hi", "Theirs"));
		press("Save", mine);
		assertEquals("Someone else changed Hello", window().title());
		assertEquals(List.of("Save mine", "Show the new one", "Back"), buttons());
		assertEquals(HELLO.replace("Hi", "Theirs"), file("scripts/Hello.java"));
		press("Back");
		assertEquals(mine, window().code());
		press("Save", mine);
		press("Save mine");
		assertNull(window());
		assertEquals(HELLO.replace("Hi", "Mine"), file("scripts/Hello.java"));

		run("edit", "Hello");
		Files.writeString(scripts.resolve("Hello.java"), HELLO.replace("Hi", "Newer"));
		press("Save", window().code().replace("Mine", "Lost"));
		press("Show the new one");
		assertTrue(window().code().contains("\"Newer\""), window().code());
		press("Close");
		assertNull(window());
	}

	/** Before it's saved, what was in the file is kept. */
	@Test
	void olderVersionsCanComeBack() throws IOException {
		platform.tick(20);
		for (String text : List.of("One", "Two")) {
			run("edit", "Hello");
			press("Save", window().code().replaceFirst("\"(Hi|One)\"", "\"" + text + "\""));
			platform.tick(60 * 20);
		}
		run("edit", "Hello");
		String unsaved = window().code() + "// more";
		press("Old versions", unsaved);
		assertEquals("Hello, before it was saved at", window().title());
		assertEquals(3, buttons().size());
		assertTrue(buttons().get(0).matches("\\d+ [A-Z][a-z]+ \\d\\d:\\d\\d"), buttons().get(0));
		press("Back");
		assertEquals(unsaved, window().code());

		press("Old versions");
		press(buttons().get(1));
		assertEquals(HELLO.replace("\t", "    "), window().code());
		assertEquals(1, above().size());
		assertTrue(above().getFirst().matches("This is how it was before .+\\. It only counts when you save it\\."), above().getFirst());
		assertEquals(HELLO.replace("Hi", "Two"), file("scripts/Hello.java"));
		press("Save");
		assertEquals(HELLO, file("scripts/Hello.java"));
		run("edit", "Hello");
		press("Old versions");
		press(buttons().get(0));
		assertTrue(window().code().contains("\"Two\""), window().code());
	}

	@Test
	void keepsTenOldVersions() throws IOException {
		for (int i = 0; i < 12; i++) {
			run("edit", "Hello");
			press("Save", window().code() + "// " + i);
			platform.tick(20);
		}
		run("edit", "Hello");
		press("Old versions");
		assertEquals(11, buttons().size());
		press(buttons().get(9));
		assertTrue(window().code().endsWith("// 1"), window().code());
		// It isn't a new version when nothing changed.
		press("Close");
		press("Don't save");
		run("edit", "Hello");
		press("Save");
		run("edit", "Hello");
		press("Old versions");
		press(buttons().get(0));
		assertTrue(window().code().endsWith("// 10"), window().code());
	}

	@Test
	void longFilesShowInParts() throws IOException {
		String methods = IntStream.range(0, 300).mapToObj(i -> "\tint number%03d() {\n\t\treturn 1%03d; // %s\n\t}\n".formatted(i, i, "x".repeat(39)))
				.collect(Collectors.joining());
		Files.writeString(scripts.resolve("Long.java"), "class Long extends Script {\n\tpublic void load() {}\n" + methods + "}\n");
		run("edit", "Long");
		assertEquals("Long.java, lines 1 to 326 of 904", window().title());
		press("Lines 327 to 651", window().code().replace("number000", "first"));
		assertEquals("Long.java, lines 327 to 651 of 904", window().title());
		assertEquals(List.of("Save", "Lines 1 to 326", "Lines 652 to 904", "Close"), buttons());
		press("Save", window().code().replace("number150", "second"));
		assertNull(window());
		assertTrue(manager.isLoaded("Long"));
		String code = file("scripts/Long.java");
		assertTrue(code.contains("\tint first() {") && code.contains("\tint second() {") && code.contains("\tint number299() {"), code);
		assertEquals(904, code.split("\n", -1).length);

		run("edit", "Long", "500");
		assertEquals("Long.java, lines 181 to 505 of 904", window().title());
		press("Close");
		Files.writeString(scripts.resolve("Long.java"), "class Long extends Script { // " + "x".repeat(20_000) + "\n\tpublic void load() {}\n}\n");
		run("edit", "Long", "1");
		assertNull(window());
		assertEquals("Line 1 of Long.java is too long for a window in the game.", steve.messages().getLast());
	}

	@Test
	void sharedCodeAndDisabledScriptsWorkToo() throws IOException {
		Files.writeString(shared.resolve("Money.java"), "class Money {\n\tstatic int of() { return 1; }\n}\n");
		Files.writeString(scripts.resolve("Bank.java"), "class Bank extends Script { public void load() { log(\"has \" + Money.of()); } }");
		Files.writeString(scripts.resolve("-Off.java"), "class Off extends Script { public void load() {} }");
		run("reload", "all");
		run("edit", "money");
		assertEquals("shared/Money.java", window().title());
		press("Save", window().code().replace("1", "2"));
		assertNull(window());
		assertEquals("[Bank] has 2", platform.logged().getLast());
		run("edit", "shared/Money");
		press("Save", window().code().replace("2;", "2"));
		assertEquals(List.of("shared/Money.java line 2: ';' expected (the old version is used)"), above());
		press("Close");

		run("edit", "Off");
		press("Save", window().code().replace("Off", "Of"));
		assertNull(window());
		assertEquals("class Of extends Script { public void load() {} }", file("scripts/-Off.java"));
		assertEquals("Saved Off. It's disabled, so it doesn't run.", steve.messages().getLast());
	}

	@Test
	void settingsCanBeChangedToo() throws IOException {
		Files.writeString(scripts.resolve("Goal.java"), """
				class Goal extends Script {
					public void load() {
						log("goal " + setting("goal", 10, "How many points you need"));
					}
				}
				""");
		run("reload", "all");
		assertEquals("[Goal] goal 10", platform.logged().getLast());
		run("info", "goal");
		assertEquals("run_command /script edit settings/Goal", click(steve.messages().indexOf("Click here to change its settings.")));
		run("edit", "settings/goal");
		assertEquals("settings/Goal.yml", window().title());
		assertTrue(window().code().endsWith("# How many points you need\ngoal: 10\n"), window().code());
		press("Save", window().code().replace("10", "20"));
		assertNull(window());
		assertEquals("[Goal] goal 20", platform.logged().getLast());

		// It's written, but it doesn't fit.
		run("edit", "settings/Goal.yml");
		press("Save", window().code().replace("20", "many"));
		assertEquals(1, above().size());
		assertTrue(above().getFirst().contains("'goal' in settings/Goal.yml is \"many\""), above().getFirst());
		press("Save", window().code().replace("many", "30"));
		assertEquals("[Goal] goal 30", platform.logged().getLast());

		// This isn't YAML any more.
		run("edit", "settings/Goal");
		String broken = window().code() + "a: b: c\n";
		press("Save", broken);
		assertEquals(List.of("It isn't saved: line 5: mapping values are not allowed here"), above());
		assertEquals(broken, window().code());
		assertTrue(file("settings/Goal.yml").endsWith("goal: 30\n"));
		press("Save", window().code().replace("a: b: c", "a:\n    b: c"));
		assertTrue(file("settings/Goal.yml").endsWith("goal: 30\na:\n    b: c\n"));

		run("edit", "settings/Hello");
		assertEquals("Hello has no settings.", steve.messages().getLast());
	}

	@Test
	void soCanTheFilesOfThePlugin() throws IOException {
		Files.writeString(folder.resolve("config.yml"), "operators-can-run-code: true\n");
		run("reload", "all");
		FakeSender alex = FakeSender.player("Alex");
		alex.op = true;
		command.onCommand(alex.sender(), null, "script", new String[] {"edit", "Config.yml"});
		CodeWindow window = platform.windows.get(alex.player());
		assertEquals("operators-can-run-code: true\n", window.code());
		window.buttons().get("Save").accept("operators-can-run-code: false\n");
		assertEquals("Saved config.yml.", alex.messages().getLast());
		command.onCommand(alex.sender(), null, "script", new String[] {"edit", "config.yml"});
		assertTrue(alex.messages().getLast().startsWith("Operators can't run code or change scripts"), alex.messages().getLast());
	}

	@Test
	void saysWhyThereIsNoWindow() throws IOException {
		run("edit");
		run("edit", "Nothing");
		run("edit", "Nothing", "5");
		Files.delete(scripts.resolve("Hello.java"));
		run("edit", "Hello");
		assertEquals(List.of("Which script? Use /script edit <script>.", "There's no script called Nothing.", "There's no script called Nothing.",
				"Hello.java is gone."), steve.messages());
		assertNull(window());

		FakeSender console = FakeSender.console();
		command.onCommand(console.sender(), null, "script", new String[] {"edit", "Hello"});
		assertEquals(List.of("Only players have a window for that. The files are in plugins/script.java."), console.messages());
	}

	/** Whoever can change a script can do anything on the server's computer. */
	@Test
	void onlyWorksForWhoCanRunCode() throws IOException {
		FakeSender alex = FakeSender.player("Alex");
		alex.op = true;
		command.onCommand(alex.sender(), null, "script", new String[] {"edit", "Hello"});
		assertEquals(List.of("Operators can't run code or change scripts, because that can do anything on the server's computer."
				+ " To allow it, change operators-can-run-code in plugins/script.java/config.yml,"
				+ " or give someone the permission script.run."), alex.messages());
		assertNull(platform.windows.get(alex.player()));

		// They may lose it while the window is open.
		run("edit", "Hello");
		CodeWindow window = window();
		steve.permissions.clear();
		window.buttons().get("Save").accept("class Hello {}");
		assertEquals(HELLO, file("scripts/Hello.java"));
		assertNull(window());
		assertTrue(steve.messages().getLast().startsWith("Operators can't run code or change scripts"), steve.messages().getLast());
	}

	/** Whoever can change it also sees where to click for that. */
	@Test
	void newScriptsCanBeChangedRightAway() {
		run("new", "Greeter");
		assertEquals("Click here to change its code.", steve.messages().get(2));
		assertEquals("run_command /script edit Greeter", click(2));
		run("info", "greeter");
		assertEquals("Click here to change its code.", steve.messages().get(4));
		assertEquals("run_command /script edit Greeter", click(4));
		steve.received.clear();
		run("new", "Greeter");
		assertEquals(List.of("There's a script called Greeter already."), steve.messages());
		steve.permissions.clear();
		run("info", "Greeter");
		assertEquals("Commands: /greeter", steve.messages().get(2));
	}

	/** In the chat, a click on an error goes to that line. */
	@Test
	void errorsCanBeClicked() throws IOException {
		Files.writeString(scripts.resolve("Hello.java"), HELLO.replace("Hi\"", "Hi"));
		run("reload", "Hello");
		assertEquals("run_command /script edit Hello 3", click(0));
		assertEquals("run_command /script edit Hello 3", click(1));
		assertFalse(steve.received.get(2).clickEvent() != null);
		Files.writeString(scripts.resolve("Hello.java"), "class Hello extends Script {\n\tpublic void load() {\n\t\tthrow new IllegalStateException();\n\t}\n}");
		steve.received.clear();
		run("reload", "Hello");
		assertEquals("run_command /script edit Hello 3", click(0));
	}

	private String click(int message) {
		ClickEvent<?> click = steve.received.get(message).clickEvent();
		return click.action() + " " + ((ClickEvent.Payload.Text) click.payload()).value();
	}
}
