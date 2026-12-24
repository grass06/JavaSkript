package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.scriptjava.internal.ScriptClassLoader;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** What fits, for scripts that get it as words. */
class CommandPatternTest extends RunningScriptTest {
	private final FakeSender steve = FakeSender.player("Steve");
	private final FakeSender alex = FakeSender.player("Alex");
	/** What the script got, or null when its code didn't run. */
	private String[] args;

	CommandPatternTest() {
		platform.online.addAll(List.of(steve.player(), alex.player()));
	}

	@Test
	void wordsCanBeAnything() throws Throwable {
		assertAccepts("<name>", "h\u00e9llo#1", "h\u00e9llo#1");
		assertAccepts("<first> <second>", "a b", "a", "b");
		assertHelps("<first> <second>", "a");
		assertHelps("<first> <second>", "");
		assertHelps("<first> <second>", "a b c");
	}

	@Test
	void playersHaveToBeOnline() throws Throwable {
		assertAccepts("<player>", "aLEX", "Alex");
		assertAccepts("<to:player>", "Steve", "Steve");
		assertAccepts("<player> <player>", "Steve Alex", "Steve", "Alex");
		assertRefuses("<player>", "Ale", "Ale isn't online.");
		platform.selectors.put("@p", List.of(alex.player()));
		assertAccepts("<player>", "@p", "Alex");
	}

	@Test
	void hiddenPlayersAreNotOnline() throws Throwable {
		steve.hidden.add(alex.player());
		assertRefuses("<player>", "Alex", "Alex isn't online.");
		use("<player>", "Alex", FakeSender.console());
		assertArrayEquals(new String[] {"Alex"}, args);
	}

	@Test
	void numbersAreWhole() throws Throwable {
		assertAccepts("<number>", "-5", "-5");
		assertAccepts("<price:number>", "+007", "7");
		for (String wrong : List.of("abc", "1.5", "1e3", "5d", "--5", "-")) {
			assertRefuses("<number>", wrong, wrong + " isn't a whole number.");
		}
	}

	@Test
	void numbersFitIntoAnInt() throws Throwable {
		assertAccepts("<number>", "2147483647", "2147483647");
		assertRefuses("<number>", "2147483648", "2147483648 is too high, the highest is 2147483647.");
		assertRefuses("<x:number>", "-99999999999999999999999", "-99999999999999999999999 is too low, the lowest is -2147483648.");
		assertAccepts("<x:1..5000000000>", "3000000000", "3000000000");
	}

	@Test
	void amountsStartAtOne() throws Throwable {
		assertAccepts("<amount>", "1", "1");
		assertRefuses("<amount>", "0", "0 is too low, the lowest is 1.");
		assertRefuses("<coins:amount>", "-100", "-100 is too low, the lowest is 1.");
	}

	@Test
	void rangesHaveTheirOwnEnds() throws Throwable {
		assertAccepts("<level:1..64>", "64", "64");
		assertRefuses("<level:1..64>", "65", "65 is too high, the highest is 64.");
		assertRefuses("<level:1..64>", "0", "0 is too low, the lowest is 1.");
		assertAccepts("<level:-5..>", "2000000000", "2000000000");
		assertRefuses("<level:-5..>", "-6", "-6 is too low, the lowest is -5.");
		assertRefuses("<level:..10>", "11", "11 is too high, the highest is 10.");
		assertRefuses("<1..6>", "7", "7 is too high, the highest is 6.");
	}

	@Test
	void decimals() throws Throwable {
		assertAccepts("<decimal>", "2.50", "2.50");
		assertAccepts("<decimal>", "-3", "-3");
		assertAccepts("<decimal>", ".5", "0.5");
		for (String wrong : List.of("abc", "NaN", "Infinity", "1e3", "5f", "1.2.3", "2,5")) {
			assertRefuses("<decimal>", wrong, wrong + " isn't a number.");
		}
		assertRefuses("<decimal>", "2000000000000000", "2000000000000000 is too high, the highest is 1000000000000000.");
	}

	@Test
	void aRangeWithADotIsForDecimals() throws Throwable {
		assertAccepts("<speed:0.5..2>", "1.25", "1.25");
		assertRefuses("<speed:0.5..2>", "0.49", "0.49 is too low, the lowest is 0.5.");
		assertAccepts("<speed:0.0..>", "0.01", "0.01");
	}

	@Test
	void items() throws Throwable {
		platform.items.addAll(List.of("diamond", "diamond_sword"));
		assertAccepts("<item>", "Diamond_Sword", "DIAMOND_SWORD");
		assertAccepts("<item>", "minecraft:diamond", "DIAMOND");
		assertRefuses("<item>", "sword", "sword isn't an item.");
	}

	@Test
	void worlds() throws Throwable {
		platform.worlds.addAll(List.of("world", "world_nether"));
		assertAccepts("<world>", "WORLD_nether", "world_nether");
		assertRefuses("<world>", "moon", "There's no world called moon.");
		assertEquals(List.of("world", "world_nether"), suggest("<world>", ""));
	}

	@Test
	void choices() throws Throwable {
		assertAccepts("<on|off>", "ON", "on");
		assertAccepts("<mode:Survival|creative>", "survival", "Survival");
		assertRefuses("<on|off>", "maybe", "maybe isn't on or off.");
		assertRefuses("<a|b|c>", "d", "d isn't a, b or c.");
		assertEquals(List.of("off", "on"), suggest("<on|off>", ""));
	}

	@Test
	void theRestIsOneArgument() throws Throwable {
		assertAccepts("<player> <message...>", "Alex hello  my friend", "Alex", "hello  my friend");
		assertAccepts("<message...>", "hi", "hi");
		assertHelps("<player> <message...>", "Alex");
	}

	@Test
	void optionalOnesAreCheckedWhenTheyAreThere() throws Throwable {
		assertAccepts("<name> [amount]", "a", "a");
		assertAccepts("<name> [amount]", "a 5", "a", "5");
		assertRefuses("<name> [amount]", "a x", "x isn't a whole number.");
		assertHelps("<name> [amount]", "");
		assertAccepts("[player] [reason...]", "");
		assertAccepts("[player] [reason...]", "Alex be nice", "Alex", "be nice");
		assertAccepts("[<player>]", "Alex", "Alex");
	}

	@Test
	void wordsWithoutBracketsHaveToBeTypedLikeThat() throws Throwable {
		assertAccepts("set <name>", "set base", "base");
		assertAccepts("set <name> to <number>", "set level to 5", "level", "5");
		assertAccepts("reload", "reload");
		assertHelps("set <name>", "get base");
		assertHelps("set <name>", "set");
		assertHelps("set <name>", "");
	}

	@Test
	void spacesTooManyDontCount() throws Throwable {
		assertAccepts("<player> <amount>", " Alex  5", "Alex", "5");
	}

	@Test
	void usageHidesWhatPlayersDontNeed() {
		assertEquals("<player> <price> <1..6> <on|off> [a|b] [reason...]",
				CommandPattern.parse("<player>  <price:1..64> <1..6> <mode:on|off> [a|b] [reason...]", false).usage());
		assertEquals("set <name>", CommandPattern.parse(" set   <name>", true).usage());
	}

	/** Those have more types, and in an old script such a word can mean something else. */
	@Test
	void typesThatNeedArgsAreJustNamesHere() throws Throwable {
		assertAccepts("<time> <location> <targets>", "soon home all", "soon", "home", "all");
	}

	@Test
	void mistakesAreExplained() {
		String types = " Use player, amount, number, decimal, item, world, a range like 1..64, or choices like on|off.";
		assertMistake("<amount:int>", "'int' isn't a type." + types);
		assertMistake("<level:1..x>", "'1..x' isn't a type." + types);
		assertMistake("<level:..>", "'..' isn't a type." + types);
		assertMistake("<level:10..1>", "10 is more than 1.");
		assertMistake("<place:location>", "'location' only works with the arguments in their own quotes, like"
				+ " command(\"name\", \"<location>\", (sender, args) -> ...).");
		assertMistake("set<name>", "Put a space before the < or [ in 'set<name>'.");
		assertMistake("<player", "The < has no >.");
		assertMistake("[player> <x>", "The [ has no ].");
		assertMistake("<>", "There's nothing between < and >.");
		assertMistake("[ ]", "There's nothing between [ and ].");
		assertMistake("<a.b>", "'a.b' can't be a name. Use letters, numbers and spaces.");
		assertMistake("<a|b c>", "'b c' can't be a choice. It has to be one word.");
		assertMistake("<a|>", "'' can't be a choice. It has to be one word.");
		assertMistake("<message...> <player>", "Only the last one can have ... in it.");
		assertMistake("<amount:number...>", "Only a name without a type can have ... in it.");
		assertMistake("[player] <amount>", "What's in [ ] has to come last.");
		assertMistake("[player] set", "What's in [ ] has to come last.");
	}

	private void assertAccepts(String pattern, String typed, String... expected) throws Throwable {
		use(pattern, typed, steve);
		assertEquals(List.of(), steve.messages(), pattern);
		assertArrayEquals(expected, args, pattern);
	}

	private void assertRefuses(String pattern, String typed, String reason) throws Throwable {
		use(pattern, typed, steve);
		assertNull(args, pattern);
		assertEquals(List.of(reason), steve.messages(), pattern);
	}

	private void assertHelps(String pattern, String typed) throws Throwable {
		use(pattern, typed, steve);
		assertNull(args, pattern);
		assertEquals(List.of("Use /x " + pattern + "."), steve.messages());
	}

	private void use(String pattern, String typed, FakeSender who) throws Throwable {
		with(pattern, () -> platform.type(("x " + typed).stripTrailing(), who));
	}

	private List<String> suggest(String pattern, String typed) throws Throwable {
		List<String>[] suggestions = new List[1];
		with(pattern, () -> suggestions[0] = platform.suggest("x " + typed, steve));
		return suggestions[0];
	}

	private void with(String pattern, Runnable test) throws Throwable {
		args = null;
		steve.received.clear();
		ScriptRuntime running = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
		start(running, script -> script.command("x " + pattern, (sender, args) -> this.args = args));
		test.run();
		running.close();
	}

	private static void assertMistake(String pattern, String message) {
		assertEquals(message, assertThrows(IllegalArgumentException.class, () -> CommandPattern.parse(pattern, false)).getMessage());
	}
}
