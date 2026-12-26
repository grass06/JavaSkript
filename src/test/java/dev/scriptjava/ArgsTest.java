package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.internal.ScriptClassLoader;
import java.util.List;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.Timeout.ThreadMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** What fits, for scripts that get it by the names of the arguments. */
class ArgsTest extends RunningScriptTest {
	private final FakeSender steve = FakeSender.player("Steve");
	private final FakeSender alex = FakeSender.player("Alex");
	/** What the script got, or null when its code didn't run. */
	private Args args;

	ArgsTest() {
		platform.online.addAll(List.of(steve.player(), alex.player()));
	}

	@Test
	void playersComeAsPlayers() throws Throwable {
		assertEquals(alex.player(), typed("<player>", "alex").player("player"));
		assertEquals(alex.player(), typed("<to:player>", "Alex").player("to"));
		assertEquals(List.of(alex.player()), typed("<players>", "Alex").players("players"));
		assertEquals("Ale isn't online.", problem("<players>", "Ale"));

		platform.selectors.put("@a", platform.online);
		assertEquals(platform.online, typed("<who:players>", "@a").players("who"));
		platform.selectors.put("@p", List.of(alex.player()));
		Args closest = typed("<player>", "@p");
		assertEquals(alex.player(), closest.player("player"));
		assertEquals("Alex", closest.text("player"));
	}

	@Test
	void playersWhoAreGone() throws Throwable {
		FakeSender bob = FakeSender.player("Bob");
		platform.gone.add(bob.player());
		assertEquals(bob.player(), typed("<who:offlineplayer>", "bob").offlinePlayer("who"));
		assertEquals("Bob", typed("<who:offlineplayer>", "bob").text("who"));
		assertEquals(alex.player(), typed("<offlineplayer>", "Alex").offlinePlayer("offlineplayer"));
		assertEquals(alex.player(), typed("<player>", "Alex").offlinePlayer("player"));
		assertEquals(steve.player(), typed("[who:offlineplayer]", "").offlinePlayer("who", steve.player()));
		assertEquals("Nobody called Eve was here yet.", problem("<offlineplayer>", "Eve"));
		platform.selectors.put("@p", List.of(alex.player()));
		assertEquals(alex.player(), typed("<offlineplayer>", "@p").offlinePlayer("offlineplayer"));
		// Also when it's someone who's online, so that the mistake doesn't only show later.
		Args wrong = typed("<who:offlineplayer>", "Alex");
		String help = "<who> isn't for args.%s. Use args.offlinePlayer(\"who\").";
		assertEquals(help.formatted("player"), assertThrows(IllegalArgumentException.class, () -> wrong.player("who")).getMessage());
		assertEquals(help.formatted("players"), assertThrows(IllegalArgumentException.class, () -> wrong.players("who")).getMessage());
		assertEquals(help.formatted("entity"), assertThrows(IllegalArgumentException.class, () -> wrong.entity("who")).getMessage());
	}

	@Test
	void entitiesAreFoundByMinecraft() throws Throwable {
		platform.selectors.put("@e[type=cow]", platform.online);
		platform.selectors.put("@n", List.of(steve.player()));
		assertEquals(platform.online, typed("<targets>", "@e[type=cow]").entities("targets"));
		assertEquals("@e[type=cow]", typed("<mobs:entities>", "@e[type=cow]").text("mobs"));
		assertEquals(steve.player(), typed("<entity>", "@n").entity("entity"));
		use("<targets>", "@e[type=pig]");
		assertNull(args);
		assertEquals(List.of("No entity was found"), steve.messages());
		use("<players>", "@r");
		assertEquals(List.of("No player was found"), steve.messages());
	}

	@Test
	void aPlayerIsAlsoAnEntityAndAList() throws Throwable {
		Args one = typed("<player>", "Alex");
		assertEquals(alex.player(), one.entity("player"));
		assertEquals(List.of(alex.player()), one.players("player"));
		assertEquals(List.of(alex.player()), one.entities("player"));
	}

	@Test
	void numbers() throws Throwable {
		assertEquals(5, typed("<amount>", "5").number("amount"));
		assertEquals(-7, typed("<x:number>", "-7").number("x"));
		assertEquals(64, typed("<level:1..64>", "64").number("level"));
		assertEquals(2.5, typed("<decimal>", "2.5").decimal("decimal"));
		assertEquals(0.75, typed("<speed:0.5..2>", ".75").decimal("speed"));
		assertEquals(3.0, typed("<number>", "3").decimal("number"));
		assertEquals("65 is too high, the highest is 64.", problem("<level:1..64>", "65"));
	}

	@Test
	void itemsAndWorlds() throws Throwable {
		platform.items.add("bread");
		platform.worlds.add("world_nether");
		assertEquals(Material.BREAD, typed("<item>", "minecraft:bread").item("item"));
		assertEquals("BREAD", typed("<item>", "bread").text("item"));
		assertEquals("world_nether", typed("<world>", "WORLD_NETHER").world("world").getName());
	}

	@Test
	void locationsLookTheSameWay() throws Throwable {
		Args args = typed("<location> <number>", "1.5 70 -3 5");
		assertEquals(new Location(null, 1.5, 70, -3, 90, 10), args.location("location"));
		assertEquals("1.5 70 -3", args.text("location"));
		assertEquals(5, args.number("number"));
		// Changing it doesn't change what the next one gets.
		args.location("location").add(1, 1, 1);
		assertEquals(1.5, args.location("location").getX());
	}

	@Test
	void vectors() throws Throwable {
		Vector up = new Vector(0, 10, -0.5);
		for (String typed : List.of("0,10,-0.5", "[0,10,-0.5]", "0 10 -.5", "[ 0, 10, -0.5 ]", "0, 10, -0.5")) {
			assertEquals(up, typed("<vector>", typed).vector("vector"), typed);
			assertEquals(5, typed("<speed:vector> <number>", typed + " 5").number("number"), typed);
		}
		for (String wrong : List.of("up", "0,10", "0,10,x", "[0,10,0", "0,10,0]", "1,2,3,4")) {
			assertEquals("Write three numbers, like 0,10,0.", problem("<vector>", wrong), wrong);
		}
		assertEquals(List.of("0,1,0"), suggest("<vector>", ""));
	}

	@Test
	void timesAreInTicks() throws Throwable {
		assertEquals(5, typed("<time>", "5t").time("time"));
		assertEquals(200, typed("<time>", "10s").time("time"));
		assertEquals(30, typed("<time>", "1.5s").time("time"));
		assertEquals(6000, typed("<delay:time>", "5M").time("delay"));
		assertEquals(108_000, typed("<time>", "1h30m").time("time"));
		assertEquals(1_728_000, typed("<time>", "1d").time("time"));
		for (String wrong : List.of("10", "s", "-5s", "5x", "5 s")) {
			assertEquals("Write a time like 10s, 5m, 2h or 1d.", problem("<time>", wrong), wrong);
		}
		assertEquals(List.of("10s", "1h", "5m"), suggest("<time>", ""));
		assertEquals(List.of("30d", "30h", "30m", "30s"), suggest("<time>", "30"));
		assertEquals(List.of(), suggest("<time>", "30s"));
	}

	/** A changed game can ask for suggestions for that much text, and the server reads it. */
	@ParameterizedTest
	@ValueSource(strings = {"1", "1,", "1 ", "1.", " ", "1s", "1s1"})
	@Timeout(value = 5, threadMode = ThreadMode.SEPARATE_THREAD)
	void longTextDoesNotFreezeTheServer(String part) throws Throwable {
		String text = part.repeat(32_000 / part.length());
		for (String type : List.of("<vector>", "<decimal>", "<number>", "<time>", "<item>", "<player>", "<world>", "<on|off>")) {
			for (String line : List.of(text + "x", "1" + text + "x", "[1,1," + text + "x")) problem(type, line);
		}
		typed("<time>", "1s".repeat(16_000));
	}

	@Test
	void text() throws Throwable {
		assertEquals("h\u00f6me", typed("<name>", "h\u00f6me").text("name"));
		assertEquals("on", typed("<on|off>", "ON").text("on|off"));
		assertEquals("off", typed("<mode:on|off>", "off").text("mode"));
		assertEquals("hi all of you", typed("<name> <message...>", "x hi all of you").text("message"));
	}

	@Test
	void whatIsLeftOutHasAFallback() throws Throwable {
		String all = "[player] [entity] [number] [decimal] [item] [world] [location] [vector] [time] [text...]";
		Args none = typed(all, "");
		assertFalse(none.has("player"));
		assertTrue(typed(all, "Alex").has("player"));
		Location place = new Location(null, 1, 2, 3);
		assertEquals(alex.player(), none.player("player", alex.player()));
		assertEquals(alex.player(), none.entity("entity", alex.player()));
		assertEquals(5, none.number("number", 5));
		assertEquals(0.5, none.decimal("decimal", 0.5));
		assertEquals(Material.CAKE, none.item("item", Material.CAKE));
		assertNull(none.world("world", null));
		assertEquals(place, none.location("location", place));
		assertEquals(new Vector(0, 1, 0), none.vector("vector", new Vector(0, 1, 0)));
		assertEquals(20, none.time("time", 20));
		assertEquals("hi", none.text("text", "hi"));

		assertEquals(3, typed("[number]", "3").number("number", 5));
		assertEquals("[number] was left out. Check it with args.has(\"number\"), or say what to use then, like args.number(\"number\", ...).",
				assertThrows(IllegalStateException.class, () -> none.number("number")).getMessage());
	}

	@Test
	void mistakesInTheCodeAreExplained() throws Throwable {
		Args args = typed("give <player> <price:number>", "give Alex 5");
		assertEquals("/x give has no argument called \"to\", only \"player\" and \"price\".",
				assertThrows(IllegalArgumentException.class, () -> args.player("to")).getMessage());
		assertThrows(IllegalArgumentException.class, () -> args.has("to"));
		assertEquals("<price> isn't for args.player. Use args.number(\"price\").",
				assertThrows(IllegalArgumentException.class, () -> args.player("price")).getMessage());
		assertEquals("<player> isn't for args.number. Use args.player(\"player\").",
				assertThrows(IllegalArgumentException.class, () -> args.number("player")).getMessage());
		assertEquals("/x has no argument called \"a\".",
				assertThrows(IllegalArgumentException.class, () -> typed("", "").text("a")).getMessage());
		assertEquals("/x give player=Alex price=5", args.toString());
	}

	@Test
	void mistakesInThePatternAreExplained() {
		assertMistake("<amount:int>", "'int' isn't a type. Use player, players, offlineplayer, entity, entities, amount, number, decimal, item, world,"
				+ " location, vector, time, a range like 1..64, or choices like on|off.");
		assertMistake("<player> <player>", "There are two called 'player'. Give one another name, like <other:player>.");
		assertMistake("<a> <b> <a:number>", "There are two called 'a'. Give one another name, like <other:player>.");
	}

	private static void assertMistake(String pattern, String message) {
		assertEquals(message, assertThrows(IllegalArgumentException.class, () -> CommandPattern.parse(pattern, true)).getMessage());
	}

	/** What the script gets. */
	private Args typed(String pattern, String typed) throws Throwable {
		use(pattern, typed);
		assertEquals(List.of(), steve.messages(), pattern);
		return args;
	}

	private String problem(String pattern, String typed) throws Throwable {
		use(pattern, typed);
		assertNull(args, pattern);
		return steve.messages().getFirst().split("\n")[0];
	}

	private void use(String pattern, String typed) throws Throwable {
		args = null;
		steve.received.clear();
		with(pattern, () -> platform.type(("x " + typed).stripTrailing(), steve));
	}

	private List<String> suggest(String pattern, String typed) throws Throwable {
		List<String>[] suggestions = new List[1];
		with(pattern, () -> suggestions[0] = platform.suggest("x " + typed, steve));
		return suggestions[0];
	}

	private void with(String pattern, Runnable test) throws Throwable {
		ScriptRuntime running = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
		start(running, script -> script.command("x", pattern, (sender, args) -> this.args = args));
		test.run();
		running.close();
	}
}
