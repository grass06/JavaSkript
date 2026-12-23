package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.internal.ScriptCompiler;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AdminCommandTest {
	private static final ScriptCompiler COMPILER = new ScriptCompiler(TestClasspath.paths());

	@TempDir
	private Path folder;
	@TempDir
	private Path sharedFolder;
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
		manager = new ScriptManager(folder, sharedFolder, COMPILER, platform, new ErrorReporter(platform, () -> 0),
				getClass().getClassLoader());
		command = new AdminCommand(manager, new Settings(() -> {
			configReads++;
			return config;
		}), saves::add);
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
				"/script run <code> - run some Java right away",
				"/script save - save the variables now"), steve.messages());
		run("dance");
		assertEquals(16, steve.messages().size());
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
	void notEveryoneCanRunCode() {
		String no = "Operators can't run code, because it can do anything on the server's computer."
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
		assertEquals(List.of("reload", "enable", "disable", "list", "run", "save"), complete(""));
		assertEquals(List.of("reload"), complete("RE"));
		assertEquals(List.of(), complete("run", ""));
		assertEquals(List.of("all", "Bad", "Good", "my games/Parkour"), complete("reload", ""));
		assertEquals(List.of("my games/Parkour"), complete("reload", "park"));
		assertEquals(List.of("Bad", "Good", "my games/Parkour"), complete("disable", ""));
		assertEquals(List.of("Off"), complete("enable", ""));
		assertEquals(List.of(), complete("list", ""));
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
