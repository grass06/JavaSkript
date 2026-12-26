package dev.scriptjava;

import static dev.scriptjava.Script.chance;
import static dev.scriptjava.Script.random;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.bukkit.World;
import org.junit.jupiter.api.Test;

class RandomTest {
	private static <T> Set<T> often(Supplier<T> code) {
		return Stream.generate(code).limit(1000).collect(Collectors.toSet());
	}

	@Test
	void wholeNumbersHaveBothEnds() {
		assertEquals(Set.of(1, 2, 3), often(() -> random(1, 3)));
		assertEquals(Set.of(-1, 0, 1), often(() -> random(1, -1)));
		assertEquals(5, random(5, 5));
		random(Integer.MIN_VALUE, Integer.MAX_VALUE);
	}

	@Test
	void numbersWithDecimals() {
		for (double number : often(() -> random(0.5, 1.5))) assertTrue(number >= 0.5 && number < 1.5);
		for (double number : often(() -> random(1, 0.5))) assertTrue(number >= 0.5 && number < 1);
		assertEquals(0.5, random(0.5, 0.5));
	}

	@Test
	void oneOfSomeThings() {
		assertEquals(Set.of("a", "b", "c"), often(() -> random(List.of("a", "b", "c"))));
		assertEquals(Set.of("heads", "tails"), often(() -> random("heads", "tails")));
		assertEquals(Set.of(World.Environment.values()), often(() -> random(World.Environment.values())));
		assertNull(random(List.of()));
		assertNull(random(new String[0]));
	}

	/** A chest with loot has more bread than diamonds. */
	@Test
	void someMoreOftenThanOthers() {
		Map<String, Integer> loot = Map.of("bread", 90, "diamond", 10, "never", 0);
		Map<String, Long> found = Stream.generate(() -> random(loot)).limit(10_000).collect(Collectors.groupingBy(thing -> thing, Collectors.counting()));
		assertEquals(Set.of("bread", "diamond"), found.keySet());
		assertTrue(found.get("diamond") > 700 && found.get("diamond") < 1300, found.toString());

		assertEquals(Set.of("a", "b"), often(() -> random(Map.of("a", 0.001, "b", 0.002))));
		assertEquals("a", random(Map.of("a", 1, "b", -5)));
		assertNull(random(Map.of()));
		assertNull(random(Map.of("never", 0)));
	}

	@Test
	void chanceIsInPercent() {
		assertFalse(often(() -> chance(0)).contains(true));
		assertFalse(often(() -> chance(100)).contains(false));
		assertEquals(Set.of(true, false), often(() -> chance(50)));
	}
}
