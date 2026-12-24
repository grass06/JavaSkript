package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.OfflinePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class PlaceholdersTest extends RunningScriptTest {
	private final FakeSender steve = FakeSender.player("Steve");
	private final FakeSender alex = FakeSender.player("Alex");
	private final FakeSender console = FakeSender.console();

	@AfterEach
	void removePlaceholders() {
		runtime.close();
		Placeholders.others = Placeholders.NO_OTHERS;
	}

	/** As if PlaceholderAPI has these. It gives text back that it doesn't know. */
	private static void others(Map<String, String> values) {
		Placeholders.others = (_, placeholder) -> values.getOrDefault(placeholder, placeholder);
	}

	private String fill(String text) {
		return Script.placeholders(steve.player(), text);
	}

	@Test
	void scriptsMakeTheirOwn() throws Throwable {
		start(script -> {
			script.placeholder("name", player -> player.getName());
			script.placeholder("top_kills_1", () -> 5);
			script.placeholder("%script_rank%", () -> "<red>Admin");
			script.placeholder("green", () -> Component.text("hi", NamedTextColor.GREEN));
			script.placeholder("nothing", () -> null);
		});
		assertEquals("Hi Steve: 5, 5", fill("Hi %script_name%: %script_top_kills_1%, %Script_Top_kills_1%"));
		assertEquals("<red>Admin|<green>hi|", fill("%script_rank%|%script_green%|%script_nothing%"));
		assertEquals("SteveSteve", fill("%script_name%%script_name%"));
	}

	@Test
	void whatNobodyKnowsStaysAsTyped() throws Throwable {
		start(script -> script.placeholder("name", player -> player.getName()));
		for (String text : List.of("", "%", "%%", "100%", "50% off, 20% more", "%script_x%", "%script%", "%player_name%", "a % b_c % d")) {
			assertEquals(text, fill(text));
		}
		assertEquals("100%ofSteve%", fill("100%of%script_name%%"));
		// There's nobody whose name it could be.
		assertEquals("%script_name%", Script.placeholders(null, "%script_name%"));
		steve.online = false;
		assertEquals("%script_name%", Script.placeholders(offline(steve), "%script_name%"));
	}

	/** Someone who isn't online is no Player. */
	private static OfflinePlayer offline(FakeSender who) {
		return (OfflinePlayer) Proxy.newProxyInstance(PlaceholdersTest.class.getClassLoader(), new Class<?>[] {OfflinePlayer.class}, who);
	}

	@Test
	void theyGoAwayWithTheScript() throws Throwable {
		start(script -> script.placeholder("a", () -> "first"));
		ScriptRuntime other = runtime(null);
		start(other, script -> {
			script.placeholder("a", () -> "second");
			script.placeholder("A", () -> "third");
		});
		assertEquals("third", fill("%script_a%"));
		other.close();
		assertEquals("first", fill("%script_a%"));
		runtime.close();
		assertEquals("%script_a%", fill("%script_a%"));
	}

	@Test
	void errorsAreReported() throws Throwable {
		start(script -> script.placeholder("bad", player -> {
			throw new IllegalStateException("oh no");
		}));
		assertEquals("a %script_bad% b", fill("a %script_bad% b"));
		assertEquals(List.of("Error in Test.java (%script_bad%): IllegalStateException: oh no"), platform.logged());
	}

	@Test
	void badNamesAreExplained() throws Throwable {
		start(script -> {
			for (String name : List.of("", "my coins", "a%b", "%script_%", "{a}")) {
				assertEquals("'" + name + "' can't be the name of a placeholder. Use letters, numbers and _, like \"coins\".",
						assertThrows(IllegalArgumentException.class, () -> script.placeholder(name, () -> 1)).getMessage());
			}
		});
	}

	@Test
	void codesOfOtherPluginsBecomeTags() {
		others(Map.of("%a_1%", "\u00a7c[Admin] \u00a77", "%a_2%", "\u00a7lBig\u00a7aGreen\u00a7rnormal",
				"%a_3%", "\u00a7x\u00a74\u00a7D\u00a7c\u00a7d\u00a7a\u00a74mint", "%a_4%", "&#4DCDA4mint", "%a_5%", "<gradient:red:#0000ff>x</gradient><b>y",
				"%a_6%", "R&B 5\u00a7", "%a_7%", "&c[Admin] &7&l", "%a_8%", "&x&4&D&c&d&A&4mint&r, Q&A&"));
		assertEquals("<red>[Admin] <gray>Steve", fill("%a_1%Steve"));
		assertEquals("<bold>Big</bold><green>Green</green>normal", fill("%a_2%"));
		assertEquals("<#4dcda4>mint|<#4dcda4>mint", fill("%a_3%|%a_4%"));
		assertEquals("<gradient:red:#0000ff>x</gradient><b>y", fill("%a_5%"));
		assertEquals("R&B 5", fill("%a_6%"));
		assertEquals("<red>[Admin] <gray><bold>Steve", fill("%a_7%Steve"));
		assertEquals("<#4dcda4>mint</#4dcda4>, Q&A&", fill("%a_8%"));
		// It's how those plugins mean it: the color goes on behind it.
		Script.send(steve.player(), "%a_1%Steve");
		assertEquals(Script.text("<red>[Admin] <gray>Steve"), steve.received.getFirst());
	}

	/** Players choose some of these themselves, like a nickname. */
	@Test
	void valuesOfOtherPluginsCanOnlyHaveColors() {
		others(Map.of("%a_1%", "<click:run_command:'/op me'>x", "%a_2%", "<cl\u00a7rick:run_command:/op>x", "%a_3%", "<click:run_command:'/op",
				"%a_4%", "me'>x", "%a_5%", "%a_6%", "%a_6%", "secret", "%a_7%", "\\", "%a_8%", "<hover:show_text:a><red>x"));
		for (String text : List.of("%a_1%", "%a_2%", "%a_3% %a_4%", "%a_8%")) {
			Component shown = Script.text(fill(text));
			assertTrue(!shown.toString().contains("ClickEvent{") && !shown.toString().contains("HoverEvent{"), shown.toString());
		}
		assertEquals("<click:run_command:'/op me'>x", FakeSender.plain(Script.text(fill("%a_1%"))));
		assertEquals(Component.text("\\").append(Component.text("x", NamedTextColor.RED)), Script.text(fill("%a_7%<red>x")));
		// Also not when it's filled in twice.
		Script.send(steve.player(), fill("%a_5%"));
		assertEquals(List.of("%a_6%"), steve.messages());
	}

	@Test
	void escapedTextStaysAsTyped() throws Throwable {
		start(script -> script.placeholder("secret", () -> "secret"));
		List<String> texts = List.of("%script_secret%", "%script_", "secret%", "<red>", "<click:run_command:'/op", "me'>x", "\\", "\\<red>", "<3", "50%", "%",
				"a < b > c", "</red>", "\\\\", "plain");
		for (String one : texts) {
			assertEquals(one, FakeSender.plain(Script.text(Script.placeholders(null, Script.escape(one)))));
			for (String two : texts) {
				steve.received.clear();
				Script.send(steve.player(), Script.escape(one) + Script.escape(two));
				assertEquals(Component.text(one + two), steve.received.getFirst().compact());
				// Not with something of the script around it either.
				Script.send(steve.player(), "<green>5% " + Script.escape(one) + ": " + Script.escape(two) + "</green> 5%");
				assertEquals("5% " + one + ": " + two + " 5%", steve.messages().getLast());
			}
		}
		assertEquals("plain", Script.escape("plain"));
	}

	@Test
	void everyoneSeesTheirOwn() throws Throwable {
		TestScript script = start(it -> it.placeholder("name", player -> player.getName()));
		Audience everyone = Audience.audience(steve.player(), alex.player(), console.sender());
		Script.send(everyone, "<red>Hi %script_name%");
		assertEquals(List.of("Hi Steve"), steve.messages());
		assertEquals(List.of("Hi Alex"), alex.messages());
		assertEquals(List.of("Hi %script_name%"), console.messages());
		assertEquals(NamedTextColor.RED, steve.received.getFirst().color());

		script.sidebar(steve.player(), "%script_name%", "Name: %script_name%");
		assertEquals("Steve", platform.boards.get(steve.player()).title);
		assertEquals("Name: Steve", platform.boards.get(steve.player()).lines[0]);
	}

	/** Some plugins don't expect that there can be no player. */
	@Test
	void theConsoleDoesntStopABroadcast() {
		Placeholders.others = (player, _) -> player.getName();
		Script.send(Audience.audience(console.sender(), steve.player()), "Hi %a_name%");
		assertEquals(List.of("Hi %a_name%"), console.messages());
		assertEquals(List.of("Hi Steve"), steve.messages());
	}

	@Test
	void otherPluginsGetCodes() throws Throwable {
		start(script -> {
			script.placeholder("rank", player -> "<red>Admin <#4DCDA4><bold>" + player.getName());
			script.placeholder("typed", () -> Script.escape("50% <red>"));
		});
		assertEquals("\u00a7cAdmin \u00a7x\u00a74\u00a7d\u00a7c\u00a7d\u00a7a\u00a74\u00a7lSteve", Placeholders.withCodes(steve.player(), "rank"));
		assertEquals("50% <red>", Placeholders.withCodes(null, "typed"));
		assertNull(Placeholders.withCodes(steve.player(), "none"));
		assertNull(Placeholders.withCodes(null, "rank"));
	}
}
