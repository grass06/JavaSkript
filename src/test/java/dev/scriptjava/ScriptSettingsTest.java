package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class ScriptSettingsTest extends RunningScriptTest {
	private Path file;

	@BeforeEach
	void setUp() {
		file = settingsFolder.resolve("Test.yml");
	}

	@Test
	void theFirstTimeTheFileIsWritten() throws Throwable {
		start(script -> {
			assertEquals(10, (int) script.setting("goal", 10, "How many points you need to win."));
			assertEquals("<gold>Won!", script.setting("messages.won", "<gold>Won!"));
			assertEquals(List.of("world"), script.setting("worlds", List.of("world"), "Where it works.", "It's off in the others."));
			assertFalse(Files.exists(file), "there may come more");
		});
		assertEquals("""
				# The settings of Test.java. When you save this file, the script loads again.

				# How many points you need to win.
				goal: 10

				messages:
				  won: <gold>Won!

				# Where it works.
				# It's off in the others.
				worlds:
				- world
				""", Files.readString(file));
	}

	@Test
	void whatSomeoneChangedCounts() throws Throwable {
		write("""
				goal: 20
				speed: 2
				open: no
				time: 21:30
				floor: stone bricks
				worlds: world_nether
				""");
		start(script -> {
			assertEquals(20, (int) script.setting("goal", 10));
			assertEquals(2.0, script.setting("speed", 0.5));
			assertEquals(false, script.setting("open", true));
			assertEquals("21:30", script.setting("time", "20:00"));
			assertEquals(LocalTime.of(21, 30), script.setting("time", LocalTime.of(20, 0)));
			assertEquals(Material.STONE_BRICKS, script.setting("floor", Material.STONE));
			assertEquals(List.of("world_nether"), script.setting("worlds", List.of("world")));
		});
		assertTrue(Files.readString(file).startsWith("goal: 20\n"), "nothing was missing");
	}

	private record Offer(Material item, int amount, double price) {}

	private record Place(String name, String permission) {}

	private record Trip(Place from, List<Place> stops) {}

	@Test
	void everyTypeCanBeASetting() throws Throwable {
		write("""
				short: 3
				big: 1_000_000
				letter: x
				mode: creative
				days: [monday, FRIDAY]
				levels: [1, 2]
				modes:
				- survival
				prices: {stone: 1, dirt: 2.5}
				offer:
				  price: 3
				offers:
				- item: bread
				  amount: 16
				  price: 2.5
				- {item: cake, amount: 1, price: 0}
				number: 5
				spot:
				  ==: Vector
				  x: 1.0
				  y: 2.0
				  z: 3.0
				nothing:
				anything: [a, 1]
				""");
		start(script -> {
			assertEquals((short) 3, script.setting("short", (short) 1));
			assertEquals(1_000_000L, script.setting("big", 5L));
			assertEquals('x', script.setting("letter", 'a'));
			assertEquals(GameMode.CREATIVE, script.setting("mode", GameMode.SURVIVAL));
			assertEquals(List.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), script.setting("days", List.of(DayOfWeek.SUNDAY)));
			assertEquals(List.of(1, 2), script.setting("levels", List.of(5)));
			assertEquals(Set.of(GameMode.SURVIVAL), script.setting("modes", Set.of(GameMode.CREATIVE)));
			assertEquals(Map.of(Material.STONE, 1.0, Material.DIRT, 2.5), script.setting("prices", Map.of(Material.SAND, 3.0)));
			assertEquals(new Offer(Material.TORCH, 8, 3), script.setting("offer", new Offer(Material.TORCH, 8, 1)));
			assertEquals(List.of(new Offer(Material.BREAD, 16, 2.5), new Offer(Material.CAKE, 1, 0)),
					script.setting("offers", List.of(new Offer(Material.TORCH, 8, 1))));
			assertEquals("5", script.setting("number", "text"));
			assertEquals(new Vector(1, 2, 3), script.setting("spot", new Vector(0, 0, 0)));
			assertEquals("usual", script.setting("nothing", "usual"));
			assertEquals(List.of("a", "1"), script.setting("anything", List.of()));
			assertEquals(0.5, script.setting("new", 0.5));
			assertEquals(List.of(new Offer(Material.TORCH, 8, 1)), script.setting("more", List.of(new Offer(Material.TORCH, 8, 1))));
		});
		assertTrue(Files.readString(file).endsWith("""
				anything: [a, 1]

				new: 0.5

				more:
				- item: TORCH
				  amount: 8
				  price: 1.0
				"""), Files.readString(file));
	}

	/** Map.of and Set.of have another order after each restart, and that looks odd in a file for people. */
	@Test
	void whatHasNoOrderIsSorted() throws Throwable {
		start(script -> {
			script.setting("prizes", Map.of("diamond 3", 10, "bread 16", 60, "golden_apple", 30));
			script.setting("levels", Map.of(10, "b", 9, "a", 100, "c"));
			script.setting("worlds", Set.of("world", "arena", "lobby"));
			Map<String, Set<?>> ordered = new LinkedHashMap<>();
			ordered.put("z", new TreeSet<>(Set.of(10, 9)));
			ordered.put("a", EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY));
			script.setting("ordered", ordered);
			script.setting("days", new EnumMap<>(Map.of(DayOfWeek.MONDAY, 1, DayOfWeek.FRIDAY, 5)));
		});
		assertEquals("""
				prizes:
				  bread 16: 60
				  diamond 3: 10
				  golden_apple: 30

				levels:
				  9: a
				  10: b
				  100: c

				worlds:
				- arena
				- lobby
				- world

				ordered:
				  z:
				  - 9
				  - 10
				  a:
				  - MONDAY
				  - FRIDAY

				days:
				  MONDAY: 1
				  FRIDAY: 5
				""", Files.readString(file).replaceFirst("#.*\n\n", ""));
	}

	/** Someone who forgets one would only see a NullPointerException, or get 0 items. */
	@Test
	void onlyWhatIsNullInTheScriptCanBeMissing() throws Throwable {
		write("""
				offers:
				- item: bread
				  price: 1
				trip:
				  from: {name: a}
				  stops:
				  - name: b
				  - {name: c, permission: vip}
				trips:
				- from: {name: a}
				  stops: []
				places:
				- permission: x
				""");
		start(script -> {
			assertEquals("'offers' in settings/Test.yml has an Offer without \"amount\".",
					messageOf(() -> script.setting("offers", List.of(new Offer(Material.TORCH, 8, 1)))));
			Trip trip = new Trip(new Place("x", "y"), List.of(new Place("z", null)));
			assertEquals(new Trip(new Place("a", null), List.of(new Place("b", null), new Place("c", "vip"))), script.setting("trip", trip));
			assertEquals(List.of(new Trip(new Place("a", null), List.of())), script.setting("trips", List.of(trip)));
			assertEquals("'places' in settings/Test.yml has a Place without \"name\".",
					messageOf(() -> script.setting("places", List.of(new Place("z", null)))));
		});
	}

	@Test
	void whatIsWrongIsExplained() throws Throwable {
		write("""
				goal: many
				half: 2.5
				huge: 3000000000
				open: maybe
				mode: survivall
				list:
				- 1
				- x
				part:
				  a: 1
				""");
		start(script -> {
			assertEquals("'goal' in settings/Test.yml is \"many\", and that isn't a number.", messageOf(() -> script.setting("goal", 10)));
			assertEquals("'half' in settings/Test.yml is \"2.5\", and that isn't a whole number.", messageOf(() -> script.setting("half", 10)));
			assertEquals("'huge' in settings/Test.yml is \"3000000000\", and that isn't a number that fits.",
					messageOf(() -> script.setting("huge", 10)));
			assertEquals("'open' in settings/Test.yml is \"maybe\", and that isn't true/false.", messageOf(() -> script.setting("open", true)));
			assertEquals("'mode' in settings/Test.yml is \"survivall\", and that isn't a GameMode.",
					messageOf(() -> script.setting("mode", GameMode.SURVIVAL)));
			assertEquals("'list' in settings/Test.yml is a list, not a number.", messageOf(() -> script.setting("list", 1)));
			assertEquals("'list' in settings/Test.yml is \"x\", and that isn't a number.", messageOf(() -> script.setting("list", List.of(1))));
			assertEquals("'part' in settings/Test.yml is a map, not text.", messageOf(() -> script.setting("part", "text")));
			assertEquals("'part' in settings/Test.yml is a map, not a list.", messageOf(() -> script.setting("part", List.of("text"))));
			assertEquals("'goal' in settings/Test.yml is \"many\", and that isn't a map.", messageOf(() -> script.setting("goal", Map.of("a", 1))));
			assertEquals("'a..b' can't be the name of a setting. Use letters, numbers, spaces and -, and a dot for a part in a part.",
					messageOf(() -> script.setting("a..b", 1)));
			assertEquals("Say what 'goal' is as long as nobody changes it.", messageOf(() -> script.setting("goal", null)));
			assertEquals("A setting can't be a Random. It can be a number, text, true/false, an enum, a time, a record, or a list or map"
					+ " of those.", messageOf(() -> script.setting("dice", new Random())));
		});
	}

	@Test
	void aBrokenFileSaysWhere() throws Throwable {
		write("goal: 10\n  more: 5\n");
		start(script -> assertEquals("settings/Test.yml can't be read (line 2: mapping values are not allowed here).",
				messageOf(() -> script.setting("goal", 10))));
		assertEquals("goal: 10\n  more: 5\n", Files.readString(file));
	}

	@Test
	void aRunningScriptCanHaveMore() throws Throwable {
		TestScript script = start(_ -> {});
		assertFalse(Files.exists(file));
		script.setting("late", 1);
		assertTrue(Files.readString(file).endsWith("\n\nlate: 1\n"));
		script.setting("later", 2);
		assertTrue(Files.readString(file).endsWith("\n\nlate: 1\n\nlater: 2\n"));
	}

	@Test
	void itNeverOverwritesWhatSomeoneSaves() throws Throwable {
		TestScript script = start(it -> it.setting("goal", 10));
		write("goal: 20\n");
		script.setting("more", 1);
		assertEquals("goal: 20\n", Files.readString(file));
	}

	@Test
	void timesCanBeWrittenAsText() {
		assertEquals(600, Script.ticks("30s"));
		assertEquals(108_000, Script.ticks("1H30m"));
		assertEquals("'soon' isn't a time. Write it like 30s, 5m or 1h30m.", messageOf(() -> Script.ticks("soon")));
	}

	private void write(String text) throws IOException {
		Files.writeString(file, text);
	}

	private static String messageOf(Executable code) {
		return assertThrows(RuntimeException.class, code).getMessage();
	}
}
