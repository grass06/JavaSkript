package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class CommandPatternTest {
	private final FakePlatform platform = new FakePlatform();
	private final FakeSender steve = FakeSender.player("Steve");
	private final FakeSender alex = FakeSender.player("Alex");

	CommandPatternTest() {
		platform.online.addAll(List.of(steve.player(), alex.player()));
	}

	@Test
	void wordsCanBeAnything() {
		assertAccepts("<name>", "home", "home");
		assertAccepts("<first> <second>", "a b", "a", "b");
		assertRefuses("<first> <second>", "a", "Use it.");
		assertRefuses("<first> <second>", "", "Use it.");
		assertRefuses("<first> <second>", "a b c", "Use it.");
	}

	@Test
	void playersHaveToBeOnline() {
		assertAccepts("<player>", "aLEX", "Alex");
		assertAccepts("<to:player>", "Steve", "Steve");
		assertRefuses("<player>", "Ale", "Ale isn't online. Use it.");
	}

	@Test
	void hiddenPlayersAreNotOnline() {
		steve.hidden.add(alex.player());
		assertRefuses("<player>", "Alex", "Alex isn't online. Use it.");
		assertEquals(List.of("Steve"), suggest("<player>", ""));
		assertArrayEquals(new String[] {"Alex"}, check("<player>", "Alex", FakeSender.console()));
	}

	@Test
	void numbersAreWhole() {
		assertAccepts("<number>", "-5", "-5");
		assertAccepts("<price:number>", "+007", "7");
		for (String wrong : List.of("abc", "1.5", "1e3", "5d", "--5", "-")) {
			assertRefuses("<number>", wrong, wrong + " isn't a whole number. Use it.");
		}
	}

	@Test
	void numbersFitIntoAnInt() {
		assertAccepts("<number>", "2147483647", "2147483647");
		assertRefuses("<number>", "2147483648", "2147483648 is too high, the highest is 2147483647. Use it.");
		assertRefuses("<x:number>", "-99999999999999999999999", "-99999999999999999999999 is too low, the lowest is -2147483648. Use it.");
	}

	@Test
	void amountsStartAtOne() {
		assertAccepts("<amount>", "1", "1");
		assertRefuses("<amount>", "0", "0 is too low, the lowest is 1. Use it.");
		assertRefuses("<coins:amount>", "-100", "-100 is too low, the lowest is 1. Use it.");
	}

	@Test
	void rangesHaveTheirOwnEnds() {
		assertAccepts("<level:1..64>", "64", "64");
		assertRefuses("<level:1..64>", "65", "65 is too high, the highest is 64. Use it.");
		assertRefuses("<level:1..64>", "0", "0 is too low, the lowest is 1. Use it.");
		assertAccepts("<level:-5..>", "2000000000", "2000000000");
		assertRefuses("<level:-5..>", "-6", "-6 is too low, the lowest is -5. Use it.");
		assertRefuses("<level:..10>", "11", "11 is too high, the highest is 10. Use it.");
		assertRefuses("<1..6>", "7", "7 is too high, the highest is 6. Use it.");
	}

	@Test
	void decimals() {
		assertAccepts("<decimal>", "2.50", "2.50");
		assertAccepts("<decimal>", "-3", "-3");
		assertAccepts("<decimal>", ".5", "0.5");
		for (String wrong : List.of("abc", "NaN", "Infinity", "1e3", "5f", "1.2.3", "2,5")) {
			assertRefuses("<decimal>", wrong, wrong + " isn't a number. Use it.");
		}
		assertRefuses("<decimal>", "2000000000000000", "2000000000000000 is too high, the highest is 1000000000000000. Use it.");
	}

	@Test
	void aRangeWithADotIsForDecimals() {
		assertAccepts("<speed:0.5..2>", "1.25", "1.25");
		assertRefuses("<speed:0.5..2>", "0.49", "0.49 is too low, the lowest is 0.5. Use it.");
		assertAccepts("<speed:0.0..>", "0.01", "0.01");
	}

	@Test
	void items() {
		platform.items.addAll(List.of("diamond", "diamond_sword"));
		assertAccepts("<item>", "Diamond_Sword", "DIAMOND_SWORD");
		assertAccepts("<item>", "minecraft:diamond", "DIAMOND");
		assertRefuses("<item>", "sword", "sword isn't an item. Use it.");
		assertEquals(List.of("diamond", "diamond_sword"), suggest("<item>", ""));
	}

	@Test
	void worlds() {
		platform.worlds.addAll(List.of("world", "world_nether"));
		assertAccepts("<world>", "WORLD_nether", "world_nether");
		assertRefuses("<world>", "moon", "There's no world called moon. Use it.");
		assertEquals(List.of("world", "world_nether"), suggest("<world>", ""));
	}

	@Test
	void choices() {
		assertAccepts("<on|off>", "ON", "on");
		assertAccepts("<mode:Survival|creative>", "survival", "Survival");
		assertRefuses("<on|off>", "maybe", "maybe isn't on or off. Use it.");
		assertRefuses("<a|b|c>", "d", "d isn't a, b or c. Use it.");
		assertEquals(List.of("on", "off"), suggest("<on|off>", ""));
	}

	@Test
	void theRestIsOneArgument() {
		assertAccepts("<player> <message...>", "Alex hello  my friend", "Alex", "hello  my friend");
		assertAccepts("<message...>", "hi", "hi");
		assertRefuses("<player> <message...>", "Alex", "Use it.");
	}

	@Test
	void optionalOnesAreCheckedWhenTheyAreThere() {
		assertAccepts("<name> [amount]", "a", "a");
		assertAccepts("<name> [amount]", "a 5", "a", "5");
		assertRefuses("<name> [amount]", "a x", "x isn't a whole number. Use it.");
		assertRefuses("<name> [amount]", "", "Use it.");
		assertAccepts("[player] [reason...]", "");
		assertAccepts("[player] [reason...]", "Alex be nice", "Alex", "be nice");
		assertAccepts("[<player>]", "Alex", "Alex");
	}

	@Test
	void spacesTooManyDontCount() {
		assertAccepts("<player> <amount>", " Alex   5", "Alex", "5");
	}

	@Test
	void usageHidesWhatPlayersDontNeed() {
		assertEquals("<player> <price> <1..6> <on|off> [a|b] [reason...]",
				CommandPattern.parse("<player>  <price:1..64> <1..6> <mode:on|off> [a|b] [reason...]").usage());
	}

	@Test
	void suggestsForTheArgumentThatIsTyped() {
		assertEquals(List.of("Steve", "Alex"), suggest("<player> <on|off>", "S"));
		assertEquals(List.of("on", "off"), suggest("<player> <on|off>", "Steve", ""));
		assertEquals(List.of("on", "off"), suggest("<player> <on|off>", "Steve", "", ""));
		assertEquals(List.of(), suggest("<player> <on|off>", "Steve", "on", ""));
		// Null means that it doesn't know, so the script can say something.
		assertNull(suggest("<name>", ""));
		assertNull(suggest("<amount>", ""));
		assertNull(suggest("<message...>", "a", "b", "c"));
	}

	@Test
	void mistakesAreExplained() {
		String types = " Use player, amount, number, decimal, item, world, a range like 1..64, or choices like on|off.";
		assertMistake("<amount:int>", "'int' isn't a type." + types);
		assertMistake("<level:1..x>", "'1..x' isn't a type." + types);
		assertMistake("<level:..>", "'..' isn't a type." + types);
		assertMistake("<level:10..1>", "10 is more than 1.");
		assertMistake("create <name>", "Put < > or [ ] around 'create'.");
		assertMistake("<player> now", "Put < > or [ ] around 'now'.");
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
	}

	private void assertAccepts(String pattern, String typed, String... args) {
		assertArrayEquals(args, check(pattern, typed, steve), pattern);
	}

	private void assertRefuses(String pattern, String typed, String reason) {
		assertEquals(reason, assertThrows(Refusal.class,
				() -> CommandPattern.parse(pattern).check(typed.split(" "), "Use it.", steve.sender(), platform)).getMessage(), pattern);
	}

	private String[] check(String pattern, String typed, FakeSender sender) {
		try {
			return CommandPattern.parse(pattern).check(typed.split(" "), "Use it.", sender.sender(), platform);
		} catch (Refusal refusal) {
			throw new AssertionError(refusal.getMessage(), refusal);
		}
	}

	private List<String> suggest(String pattern, String... words) {
		return CommandPattern.parse(pattern).suggest(words, steve.sender(), platform);
	}

	private static void assertMistake(String pattern, String message) {
		assertEquals(message, assertThrows(IllegalArgumentException.class, () -> CommandPattern.parse(pattern)).getMessage());
	}
}
