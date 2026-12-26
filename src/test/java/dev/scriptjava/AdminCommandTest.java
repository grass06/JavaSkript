package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.internal.ScriptClassLoader;
import dev.scriptjava.internal.ScriptCompiler;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Zombie;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AdminCommandTest {
	private static final ScriptCompiler COMPILER = new ScriptCompiler(TestClasspath.paths());

	@TempDir
	private Path folder;
	@TempDir
	private Path sharedFolder;
	@TempDir
	private Path settingsFolder;
	private final FakePlatform platform = new FakePlatform();
	private final FakeSender steve = FakeSender.player("Steve");
	private final List<CommandSender> saves = new ArrayList<>();
	private final YamlConfiguration config = new YamlConfiguration();
	private int configReads;
	private ScriptManager manager;
	private AdminCommand command;

	@BeforeEach
	void setUp() throws IOException {
		Files.writeString(folder.resolve("Good.java"), "class Good extends Script { public void load() {} }");
		Files.writeString(folder.resolve("Bad.java"), "class Bad extends Script {}");
		Files.writeString(folder.resolve("-Off.java"), "class Off extends Script { public void load() {} }");
		Files.createDirectories(folder.resolve("my games"));
		Files.writeString(folder.resolve("my games/Parkour.java"), "class Parkour extends Script { public void load() {} }");
		Files.createDirectories(folder.resolve("-old"));
		Files.writeString(folder.resolve("-old/Shop.java"), "");
		manager = new ScriptManager(folder, sharedFolder, settingsFolder, COMPILER, platform, new ErrorReporter(platform, () -> 0),
				getClass().getClassLoader(), ScriptFolderTest.noLibraries(platform));
		command = new AdminCommand(manager, platform, new Settings(() -> {
			configReads++;
			return config;
		}), saves::add, settingsFolder);
	}

	/** Otherwise their mobs and items are still there in the next test. */
	@AfterEach
	void unload() {
		manager.unloadAll();
	}

	@AfterAll
	static void close() {
		COMPILER.close();
	}

	@Test
	void showsWhatItCanDo() {
		run();
		assertEquals(List.of(
				"script.java runs scripts written in Java.",
				"/script reload <script> - load a script again",
				"/script reload all - load every script again, and the settings",
				"/script enable <script> - turn a disabled script on",
				"/script disable <script> - turn a script off",
				"/script list - show all scripts",
				"/script info [script] - what a script does, and how much time it takes",
				"/script new <name> - make a new script",
				"/script example [name] - add one of the scripts from the docs",
				"/script get <link> - get a script from a website, like GitHub",
				"/script edit <script> [line] - change a script in a window in the game",
				"/script copy <here|hand|block|area> - get the code for something in the game",
				"/script events - see which events happen while you do something",
				"/script item <name> [player] - give someone an item that a script made",
				"/script enchant <name> [level] [player] - put an enchantment of a script on what someone holds",
				"/script mob <name> [player] - spawn a mob that a script made",
				"/script run <code> - run some Java right away",
				"/script save - save the variables now"), steve.messages());
		run("dance");
		assertEquals(36, steve.messages().size());
	}

	@Test
	void runsSubcommands() {
		run("reload", "all");
		assertTrue(steve.messages().getLast().matches("Reloaded 2 scripts in \\d+ ms\\. 1 failed: Bad\\."), steve.messages().getLast());
		assertEquals(1, configReads);
		run("Reload", "my", "games/Parkour");
		assertTrue(steve.messages().getLast().matches("Reloaded my games/Parkour in \\d+ ms\\."), steve.messages().getLast());
		run("disable", "good");
		assertEquals("Disabled Good.", steve.messages().getLast());
		run("enable", "Good");
		assertTrue(steve.messages().getLast().matches("Enabled Good in \\d+ ms\\."), steve.messages().getLast());
		run("save");
		assertEquals(List.of(steve.sender()), saves);
		assertEquals(1, configReads);
	}

	@Test
	void givesTheItemsOfScripts() throws Exception {
		FakeSender alex = FakeSender.player("Alex");
		FakeSender console = FakeSender.console();
		platform.online.addAll(List.of(steve.player(), alex.player()));
		run("item");
		ScriptRuntime script = new ScriptRuntime("Magic", "Magic.java", platform, null, null, ScriptSettings.none());
		script.customItem("Wand", new FakeItem("stick"));
		script.customItem("gem", new FakeItem("diamond"));
		try {
			assertEquals(List.of("gem", "wand"), complete("item", ""));
			assertEquals(List.of("wand"), complete("item", "W"));
			assertEquals(List.of("Alex"), complete("item", "wand", "a"));
			run("item");
			run("item", "sword");
			run("item", "WAND");
			run("item", "gem", "alex");
			run("item", "gem", "Bob");
			command.onCommand(console.sender(), null, "script", new String[] {"item", "wand"});
		} finally {
			script.close();
		}
		assertEquals(List.of("No script has an item now. They make one with customItem(\"name\", ...).",
				"Which item? These are there: gem, wand.", "There's no item called 'sword', only gem and wand.",
				"Steve has a new item: wand.", "Alex has a new item: gem.", "Bob isn't online."), steve.messages());
		assertEquals(List.of("Who gets it? Use /script item wand <player>."), console.messages());
		assertEquals(List.of("got stick"), steve.shown);
		assertEquals(List.of("got diamond"), alex.shown);
	}

	@Test
	void putsTheEnchantmentsOfScriptsOnItems() throws Exception {
		FakeSender alex = FakeSender.player("Alex");
		FakeSender console = FakeSender.console();
		platform.online.addAll(List.of(steve.player(), alex.player()));
		FakeItem sword = new FakeItem("sword");
		steve.hand = sword;
		FakeItem nothing = new FakeItem("air") {
			@Override
			public boolean isEmpty() {
				return true;
			}
		};
		alex.hand = nothing;
		run("enchant");
		ScriptRuntime script = new ScriptRuntime("Magic", "Magic.java", platform, null, null, ScriptSettings.none());
		ScriptEnchant fire = script.customEnchant("Fire", "<red>Fire", 3);
		try {
			assertEquals(List.of("fire"), complete("enchant", ""));
			assertEquals(List.of("1", "2", "3"), complete("enchant", "FIRE", ""));
			assertEquals(List.of(), complete("enchant", "ice", ""));
			assertEquals(List.of("Alex"), complete("enchant", "fire", "2", "a"));
			assertEquals(List.of(), complete("enchant", "fire", "2", "alex", ""));
			run("enchant", "ice");
			run("enchant", "fire", "alex");
			run("enchant", "fire", "0");
			run("enchant", "fire", "256");
			run("enchant", "fire", "1", "Bob");
			run("enchant", "fire", "1", "alex");
			run("enchant", "fire");
			assertEquals(1, fire.level(sword));
			command.onCommand(console.sender(), null, "script", new String[] {"enchant", "Fire", "3"});
			command.onCommand(console.sender(), null, "script", new String[] {"enchant", "Fire", "3", "steve"});
			assertEquals(3, fire.level(sword));
		} finally {
			script.close();
		}
		assertEquals(List.of("No script has an enchantment now. They make one with customEnchant(\"name\", ...).",
				"There's no enchantment called 'ice', only fire.", "'alex' isn't a level. Use /script enchant fire [level] [player].",
				"'0' isn't a level. Use /script enchant fire [level] [player].", "'256' isn't a level. Use /script enchant fire [level] [player].",
				"Bob isn't online.", "Alex holds nothing.", "The item of Steve has Fire I now."), steve.messages());
		assertEquals(List.of("Whose item? Use /script enchant fire 3 <player>.", "The item of Steve has Fire III now."), console.messages());
	}

	@Test
	void spawnsTheMobsOfScripts() {
		FakeSender alex = FakeSender.player("Alex");
		FakeSender console = FakeSender.console();
		platform.online.addAll(List.of(steve.player(), alex.player()));
		FakeWorld world = new FakeWorld("world");
		steve.place = world.at(1, 64, 1);
		alex.place = world.at(2, 64, 2);
		run("mob");
		ScriptRuntime script = new ScriptRuntime("Boss", "Boss.java", platform, new ErrorReporter(platform, () -> 0),
				new ScriptClassLoader(Map.of(), getClass().getClassLoader()), ScriptSettings.none());
		script.customMob("King", Zombie.class, "", null);
		script.customMob("bad", Zombie.class, "", _ -> {
			throw new IllegalStateException("no");
		});
		try {
			assertEquals(List.of("bad", "king"), complete("mob", ""));
			assertEquals(List.of("Alex"), complete("mob", "king", "a"));
			assertEquals(List.of(), complete("mob", "king", "alex", ""));
			run("mob", "queen");
			run("mob", "king");
			run("mob", "KING", "alex");
			run("mob", "bad");
			command.onCommand(console.sender(), null, "script", new String[] {"mob", "king"});
		} finally {
			script.close();
		}
		assertEquals(List.of("No script has a mob now. They make one with customMob(\"name\", ...).",
				"There's no mob called 'queen', only bad and king.", "A king is where Steve is.", "A king is where Alex is."), steve.messages());
		assertEquals(List.of("Where? Use /script mob king <player>."), console.messages());
		assertEquals(List.of(steve.place, alex.place), platform.spawned.stream().map(mob -> mob.place).toList());
	}

	@Test
	void notEveryoneCanRunCode() {
		String no = "Operators can't run code or change scripts, because that can do anything on the server's computer."
				+ " To allow it, change operators-can-run-code in plugins/script.java/config.yml, or give someone the permission script.run.";
		run("run", "1", "+", "2");
		steve.op = true;
		run("run", "1", "+", "2");
		assertEquals(List.of(no, no), steve.messages());
		config.set("operators-can-run-code", true);
		run("reload", "all");
		run("run", "1", "+", "2");
		assertEquals("= 3", steve.messages().getLast());
		steve.op = false;
		run("run", "1");
		assertEquals(no, steve.messages().getLast());
		run("get", "https://127.0.0.1/Shop.java");
		assertEquals(no, steve.messages().getLast());

		config.set("operators-can-run-code", false);
		run("reload", "all");
		for (FakeSender allowed : List.of(FakeSender.console(), FakeSender.player("Alex", "script.run"))) {
			command.onCommand(allowed.sender(), null, "script", new String[] {"RUN", "1 + 3"});
			assertEquals(List.of("= 4"), allowed.messages());
		}
	}

	@Test
	void asksForTheScript() {
		run("reload");
		run("enable");
		run("disable");
		assertEquals(List.of("Which script? Use /script reload <script> or /script reload all.",
				"Which script? Use /script enable <script>.", "Which script? Use /script disable <script>."), steve.messages());
	}

	@Test
	void listsScriptsByWhatTheyDo() throws IOException {
		manager.loadAll();
		Files.writeString(folder.resolve("Added.java"), "class Added extends Script { public void load() {} }");
		run("list");
		assertEquals(List.of(
				"Loaded (2): Good, my games/Parkour",
				"Failed (1):",
				"  Bad.java line 1: Bad is not abstract and does not override abstract method load() in Script",
				"New, not loaded yet (1): Added",
				"Disabled (2): -old/Shop, Off"), steve.messages());
		assertEquals(NamedTextColor.GREEN, steve.received.get(0).color());
		assertEquals(NamedTextColor.RED, steve.received.get(1).color());
	}

	/** In the game, a click on a name does something with that script. */
	@Test
	void namesInTheListCanBeClicked() throws IOException {
		manager.loadAll();
		Files.writeString(folder.resolve("Added.java"), "class Added extends Script { public void load() {} }");
		run("list");
		Map<String, String> clicks = new LinkedHashMap<>();
		steve.received.forEach(line -> Stream.concat(Stream.of(line), line.children().stream()).filter(part -> part.clickEvent() != null)
				.forEach(part -> clicks.put(((TextComponent) part).content().strip(), part.clickEvent().action() + " " + clicked(part))));
		assertEquals(Map.of("Good", "run_command /script info Good", "my games/Parkour", "run_command /script info my games/Parkour",
				"Bad.java line 1: Bad is not abstract and does not override abstract method load() in Script",
				"suggest_command /script reload Bad", "Added", "suggest_command /script reload Added",
				"Off", "suggest_command /script enable Off", "-old/Shop", "suggest_command /script enable -old/Shop"), clicks);
	}

	private static String clicked(Component text) {
		return ((ClickEvent.Payload.Text) text.clickEvent().payload()).value();
	}

	@Test
	void showsWhatAScriptDoes() throws IOException {
		Files.writeString(folder.resolve("Busy.java"), """
				class Busy extends Script {
					public void load() {
						command("busy", (sender, args) -> {}).aliases("b");
						command("busy", "stop", (sender, args) -> {});
						command("another", (sender, args) -> {});
						on(PlayerQuitEvent.class, event -> {});
						on(PlayerQuitEvent.class, event -> {});
						on(AsyncChatEvent.class, event -> {});
						every(20, () -> {});
						every(20, () -> {});
						later(20, () -> {});
						steps(() -> pause(100));
						placeholder("busy", () -> 1);
					}
				}
				""");
		manager.loadAll();
		platform.tick(3 * 60 * 20);
		run("info", "busy");
		assertEquals(List.of("Busy was loaded 3 minutes ago.", "Commands: /another, /busy", "Events: AsyncChatEvent, PlayerQuitEvent",
				"Placeholders: busy", "Running: 2 every"), steve.messages().subList(0, 5));
		assertTrue(steve.messages().get(5).matches("It takes \\d+\\.\\d\\d% of the server's time:"), steve.messages().get(5));
		assertTrue(steve.messages().get(6).matches("  \\d+\\.\\d\\d% (every|later|steps) \\(\\d+ times?\\)"), steve.messages().get(6));
		assertEquals(9, steve.messages().size());

		steve.received.clear();
		run("info", "Good");
		run("info", "Bad");
		run("info", "off");
		run("info", "nothing");
		assertEquals(List.of("Good was loaded 3 minutes ago.", "It didn't do anything in the last minute.", "Bad doesn't work:",
				"  Bad.java line 1: Bad is not abstract and does not override abstract method load() in Script", "Off is disabled.",
				"There's no script called nothing."), steve.messages());

		steve.received.clear();
		run("info");
		assertTrue(steve.messages().getFirst().matches("All scripts together take \\d+\\.\\d\\d% of the server's time:"), steve.messages().getFirst());
		assertTrue(steve.messages().get(1).matches("  \\d+\\.\\d\\d% Busy"), steve.messages().get(1));
		assertEquals(List.of("  0.00% Good", "  0.00% my games/Parkour"), steve.messages().subList(2, 4));
	}

	@Test
	void makesNewScripts() throws IOException {
		run("new");
		run("new", "Greeter");
		assertEquals(List.of("How should it be called? Use /script new <name>.",
				"Greeter is in scripts/Greeter.java now, and it has a command: /greeter."), steve.messages().subList(0, 2));
		assertTrue(steve.messages().get(2).matches("Loaded Greeter in \\d+ ms\\."), steve.messages().get(2));
		assertEquals("""
				public class Greeter extends Script {
					@Override
					public void load() {
						playerCommand("greeter", (player, args) -> {
							send(player, "<green>It works!");
						});
					}
				}
				""", Files.readString(folder.resolve("Greeter.java")));
		platform.type("greeter", steve);
		assertEquals("It works!", steve.messages().getLast());

		steve.received.clear();
		run("new", "my", "games/new", "ones/Race.java");
		assertTrue(manager.isLoaded("my games/new ones/Race"));
		steve.received.clear();
		for (String wrong : List.of("my-script", "1st", "class", "../Up", ".hidden/Up", "-Off", "a//b", "a/", "x?")) run("new", wrong);
		assertEquals(9, steve.messages().size());
		for (String message : steve.messages()) assertTrue(message.endsWith("can't be the name of a script. Use letters, numbers and _, like Shop."), message);
		steve.received.clear();
		run("new", "good");
		run("new", "Off");
		run("new", "bad");
		assertEquals(List.of("There's a script called Good already.", "There's a script called Off already.", "There's a script called Bad already."),
				steve.messages());
	}

	/** They're the ones of the docs. */
	@Test
	void addsExamples() throws IOException {
		Map<String, String> inDocs = Examples.inDocs();
		run("example");
		assertEquals("These are there. Click on one, or use /script example <name>.", steve.messages().getFirst());
		assertEquals("  Homes - /home set, /home, /home delete and /home list. Players can have more than one, like /home set mine and then /home mine.",
				steve.messages().get(1));
		List<String> names = complete("example", "");
		assertEquals(names.size() + 1, steve.messages().size());
		assertTrue(names.size() > 10 && inDocs.keySet().containsAll(names), names.toString());
		for (String name : names) {
			steve.received.clear();
			run("example", name.toLowerCase(Locale.ROOT));
			assertEquals(name + " is in scripts/" + name + ".java now.", steve.messages().getFirst());
			String code = Files.readString(folder.resolve(name + ".java"));
			assertTrue(code.startsWith("// ") && code.endsWith("\n" + inDocs.get(name) + "\n"), code);
		}
		steve.received.clear();
		run("example", "Homes");
		run("example", "Nothing");
		assertEquals(List.of("There's a script called Homes already.", "There's no example called Nothing. /script example shows them all."), steve.messages());
		assertEquals(List.of("Warps"), complete("example", "wa"));
		assertEquals(List.of(), complete("get", "h"));
	}

	@Test
	void listsAndCompletesSharedCode() throws IOException {
		Files.writeString(sharedFolder.resolve("Money.java"), "class Money {}");
		Files.writeString(sharedFolder.resolve("Bank.java"), "class Bank {}");
		manager.loadAll();
		run("list");
		assertEquals(List.of("Loaded (2): Good, my games/Parkour", "Shared (2): Bank, Money"), steve.messages().subList(0, 2));
		assertEquals(List.of("shared/Money"), complete("reload", "mon"));
		assertEquals(List.of("shared/Bank", "shared/Money"), complete("reload", "sha"));
		assertEquals(List.of(), complete("disable", "mon"));
	}

	@Test
	void saysSoWhenThereAreNoScripts() throws IOException {
		try (var files = Files.walk(folder)) {
			files.filter(Files::isRegularFile).toList().forEach(file -> file.toFile().delete());
		}
		run("list");
		assertEquals(List.of("There are no scripts yet. Put .java files in plugins/script.java/scripts."), steve.messages());
	}

	@Test
	void completesSubcommandsAndScripts() {
		assertEquals(List.of("reload", "enable", "disable", "list", "info", "new", "example", "get", "edit", "copy", "events", "item", "enchant", "mob", "run", "save"), complete(""));
		assertEquals(List.of("here", "hand"), complete("copy", "H"));
		assertEquals(List.of("reload"), complete("RE"));
		assertEquals(List.of(), complete("run", ""));
		assertEquals(List.of("all", "Bad", "Good", "my games/Parkour"), complete("reload", ""));
		assertEquals(List.of("my games/Parkour"), complete("reload", "park"));
		assertEquals(List.of("Bad", "Good", "my games/Parkour"), complete("disable", ""));
		assertEquals(List.of("Off"), complete("enable", ""));
		assertEquals(List.of("Good"), complete("info", "g"));
		assertEquals(List.of(), complete("list", ""));
		assertEquals(List.of("-old/Shop", "Bad", "Good", "my games/Parkour", "Off", "config.yml", "texts.yml"), complete("edit", ""));
		// The client only replaces the last word.
		assertEquals(List.of("games/Parkour"), complete("reload", "my", "ga"));
	}

	private void run(String... args) {
		assertTrue(command.onCommand(steve.sender(), null, "script", args));
	}

	private List<String> complete(String... args) {
		return command.onTabComplete(steve.sender(), null, "script", args);
	}
}
