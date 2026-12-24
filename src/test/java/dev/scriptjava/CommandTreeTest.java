package dev.scriptjava;

import static dev.scriptjava.Script.seconds;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import dev.scriptjava.ArgumentType.Typed;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Several commands with the same name in one script. */
class CommandTreeTest extends RunningScriptTest {
	private final FakeSender steve = FakeSender.player("Steve");

	CommandTreeTest() {
		platform.online.add(steve.player());
	}

	private void startHome() throws Throwable {
		start(script -> {
			script.playerCommand("home", "", (player, args) -> heard.add("go"));
			script.playerCommand("home", "set <name>", (player, args) -> heard.add("set " + args.text("name"))).aliases("h");
			script.playerCommand("home delete <name>", (player, args) -> heard.add("delete " + args[0])).permission("home.delete");
			script.playerCommand("home", "list [page:number]", (player, args) -> heard.add("list " + args.number("page", 1)));
		});
	}

	@Test
	void theyAreOneCommandWithSubcommands() throws Throwable {
		startHome();
		assertEquals(1, platform.commands.size());
		for (String line : List.of("home", "home set base", "h set hut", "home list", "home list 3")) platform.type(line, steve);
		platform.type("home delete base", FakeSender.player("Alex", "home.delete"));
		assertEquals(List.of("go", "set base", "set hut", "list 1", "list 3", "delete base"), heard);
		assertEquals(List.of(), steve.messages());
	}

	@Test
	void subcommandsAreSuggestedAndExplained() throws Throwable {
		startHome();
		platform.type("home sett x", steve);
		platform.type("home set", steve);
		platform.type("home list x", steve);
		platform.type("home list 1 2", steve);
		assertEquals(List.of("Use /home, /home set <name> or /home list [page].", "Use /home set <name>.",
				"x isn't a whole number.", "Use /home list [page]."), steve.messages());
		assertEquals(List.of("list", "set"), platform.suggest("home ", steve));
	}

	@Test
	void eachHasItsOwnPermission() throws Throwable {
		start(script -> {
			script.command("kit", "vip", (sender, args) -> heard.add("vip")).permission("kit.vip");
			script.command("kit", "", (sender, args) -> heard.add("kit")).permission("kit.use");
		});
		platform.type("kit", steve);
		platform.type("kit vip", steve);
		assertEquals(Set.of("Unknown command\n<--[HERE]"), Set.copyOf(steve.messages()));
		FakeSender vip = FakeSender.player("Vip", "kit.vip");
		platform.type("kit vip", vip);
		platform.type("kit", vip);
		assertEquals(List.of("vip"), heard);
		assertEquals(List.of("You don't have permission to use /kit."), vip.messages());
	}

	@Test
	void onlyTheOnesThatSomeoneCanUseAreSuggested() throws Throwable {
		start(script -> {
			script.playerCommand("warp", "<name>", (player, args) -> {}).tabComplete((player, args) -> List.of("spawn"));
			script.playerCommand("warp", "set <name>", (player, args) -> {}).permission("warp.set");
		});
		assertEquals(List.of("spawn"), platform.suggest("warp ", steve));
		assertEquals(List.of("set", "spawn"), platform.suggest("warp ", FakeSender.player("Alex", "warp.set")));
	}

	@Test
	void eachHasItsOwnCooldown() throws Throwable {
		start(script -> {
			script.command("bonus", "daily", (sender, args) -> heard.add("daily")).cooldown(seconds(60));
			script.command("bonus", "small", (sender, args) -> heard.add("small"));
			script.playerCommand("bonus reset", (player, args) -> Script.resetCooldown("/bonus daily", player));
		});
		for (String line : List.of("bonus daily", "bonus daily", "bonus small", "bonus reset", "bonus daily")) platform.type(line, steve);
		assertEquals(List.of("daily", "small", "daily"), heard);
		assertEquals(List.of("You can use /bonus daily again in 1 minute."), steve.messages());
	}

	@Test
	void theFirstOneThatFitsRuns() throws Throwable {
		start(script -> {
			script.command("info", "<player>", (sender, args) -> heard.add("player " + args.player("player").getName()));
			script.command("info", "<number>", (sender, args) -> heard.add("number " + args.number("number")));
			script.command("info", "<name>", (sender, args) -> heard.add("name " + args.text("name")));
			script.command("info", "player", (sender, args) -> heard.add("the word"));
		});
		for (String line : List.of("info steve", "info 5", "info x", "info player")) platform.type(line, steve);
		assertEquals(List.of("player Steve", "number 5", "name x", "the word"), heard);
	}

	/** Many plugins run commands, and someone can be gone at that moment. */
	@Test
	void aWrongValueIsNoErrorForOtherPlugins() throws Throwable {
		start(script -> {
			script.command("pay", "<player> <amount> [note:gift|debt]", (sender, args) -> heard.add("paid"));
			script.command("look", "<player>", (sender, args) -> heard.add("at " + args.player("player").getName()));
			script.command("look", "<direction:up|down>", (sender, args) -> heard.add(args.text("direction")));
		});
		assertTrue(platform.accepts("pay Bob x", steve));
		platform.type("pay Bob x", steve);
		platform.type("pay Steve x", steve);
		platform.type("pay Bob", steve);
		platform.type("pay Steve", steve);
		assertEquals(List.of("Bob isn't online.", "x isn't a whole number.", "Bob isn't online.",
				"Use /pay <player> <amount> [gift|debt]."), steve.messages());
		assertEquals(List.of("debt", "gift"), platform.suggest("pay Bob x ", steve));

		// It's something else when the other one fits.
		platform.type("look down", steve);
		platform.type("look steve", steve);
		assertEquals(List.of("down", "at Steve"), heard);
	}

	/** Minecraft 26.4 doesn't say it while it reads the line. */
	@Test
	void whoTypesIsOnlyNeededWhenTheCommandRuns() throws Throwable {
		FakeSender alex = FakeSender.player("Alex");
		platform.online.add(alex.player());
		start(script -> {
			script.command("pay", "<amount>", (sender, args) -> {});
			script.command("find", "<player>", (sender, args) -> {});
		});
		assertEquals("5", readWithoutSender("pay", "amount", "5").find(steve.source()).text());
		Typed player = readWithoutSender("find", "player", "aLEX");
		assertEquals("Alex", player.find(steve.source()).text());
		steve.hidden.add(alex.player());
		assertEquals("aLEX isn't online.", assertThrows(Refusal.class, () -> player.find(steve.source())).getMessage());
	}

	private Typed readWithoutSender(String command, String argument, String typed) throws Throwable {
		ArgumentType<?> type = ((ArgumentCommandNode<?, ?>) platform.command(command).node(command).getChild(argument)).getType();
		return (Typed) type.parse(new StringReader(typed), "not a sender");
	}

	@Test
	void argumentsWithTheSameNameStayApart() throws Throwable {
		start(script -> {
			script.command("pay", "<who:player> <price:number>", (sender, args) -> heard.add("one " + args.number("price")));
			script.command("pay", "all <who:number>", (sender, args) -> heard.add("all " + args.number("who")));
			script.command("pay", "<who:1..5>", (sender, args) -> heard.add("few " + args.number("who")));
		});
		for (String line : List.of("pay Steve 7", "pay all 8", "pay 3")) platform.type(line, steve);
		assertEquals(List.of("one 7", "all 8", "few 3"), heard);
	}

	@Test
	void theSameOneAgainReplacesIt() throws Throwable {
		TestScript script = start(it -> {
			it.command("a", (sender, args) -> heard.add("old"));
			it.command("a", (sender, args) -> heard.add("new"));
		});
		platform.type("a", steve);
		platform.type("a x", steve);
		assertEquals(List.of("new", "new"), heard);
		// Also when it's added later, and other ones stay.
		script.command("a", "", (sender, args) -> heard.add("newest"));
		script.command("a", "b", (sender, args) -> heard.add("b"));
		platform.tick(1);
		platform.type("a", steve);
		platform.type("a b", steve);
		assertEquals(List.of("newest", "b"), heard.subList(2, 4));
		assertEquals(1, platform.commands.size());
		runtime.close();
		assertNull(platform.command("a"));
	}

	@Test
	void anotherScriptsCommandIsNotMixedIn() throws Throwable {
		start(script -> script.command("mine", "a", (sender, args) -> heard.add("first a")));
		ScriptRuntime other = runtime(null);
		start(other, script -> script.command("mine", "b", (sender, args) -> heard.add("second b")));
		platform.type("mine b", steve);
		platform.type("mine a", steve);
		assertEquals(List.of("Use /mine b."), steve.messages());
		other.close();
		platform.type("mine a", steve);
		assertEquals(List.of("second b", "first a"), heard);
	}
}
