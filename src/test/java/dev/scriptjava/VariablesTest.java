package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.configuration.serialization.ConfigurationSerializable;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VariablesTest {
	@TempDir
	private Path folder;
	private final Variables vars = new Variables();
	private final Player steve = FakeSender.player("Steve").player();
	private final Player alex = FakeSender.player("Alex").player();

	@Test
	void readsTypedValuesAndFallbacks() {
		vars.set("whole", 5L);
		vars.set("decimal", 2.5f);
		vars.set("text", "hi");
		vars.set("flag", true);
		vars.set("place", new Location(null, 1, 2, 3));
		assertEquals(5, vars.getInt("whole"));
		assertEquals(5L, vars.getLong("whole"));
		assertEquals(5.0, vars.getDouble("whole"));
		assertEquals(5L, vars.get("whole", Long.class));
		assertEquals(2.5, vars.getDouble("decimal"));
		assertEquals(2, vars.getInt("decimal"));
		assertEquals("hi", vars.getString("text"));
		assertEquals("5", vars.getString("whole"));
		assertTrue(vars.getBoolean("flag"));
		assertEquals(new Location(null, 1, 2, 3), vars.getLocation("place"));

		assertEquals(0, vars.getInt("none"));
		assertEquals(7, vars.getInt("none", 7));
		assertEquals(7L, vars.getLong("none", 7));
		assertEquals(0.5, vars.getDouble("none", 0.5));
		assertEquals("x", vars.getString("none", "x"));
		assertTrue(vars.getBoolean("none", true));
		Location usual = new Location(null, 4, 5, 6);
		assertEquals(usual, vars.getLocation("none", usual));
		assertEquals(new Location(null, 1, 2, 3), vars.getLocation("place", usual));
		assertNull(vars.getItemStack("none", null));
		assertEquals(new Vector(1, 2, 3), vars.get("none", Vector.class, new Vector(1, 2, 3)));
		assertEquals(5L, vars.get("whole", Long.class, 1L));
		assertEquals(usual, vars.of(steve).getLocation("none", usual));
		assertNull(vars.get("none"));
		assertNull(vars.getString("none"));
		assertNull(vars.getLocation("none"));
		assertNull(vars.getItemStack("none"));
		assertNull(vars.get("none", Vector.class));
		assertEquals(List.of(), vars.getList("none"));
	}

	@Test
	void wrongTypesAreExplained() {
		vars.set("text", "hi");
		vars.set("big", 3_000_000_000L);
		assertEquals("Variable 'text' holds text, not a number.", messageOf(() -> vars.getInt("text")));
		assertEquals("Variable 'text' holds text, not a Location.", messageOf(() -> vars.getLocation("text")));
		assertEquals("Variable 'text' holds text, not a list.", messageOf(() -> vars.getList("text")));
		assertEquals("Variable 'big' holds a number, not true/false.", messageOf(() -> vars.getBoolean("big", true)));
		assertEquals("Variable 'big' is too big for an int: 3000000000. Use getLong, or long instead of int.", messageOf(() -> vars.getInt("big")));
	}

	@Test
	void keysListChildrenAndDeleteRemovesTheBranch() {
		vars.set("coins.steve", 1);
		vars.set("coins.alex.bank", 2);
		vars.set("coins.alex.wallet", 3);
		vars.set("coinsold", 4);
		vars.set("coins-old", 5);
		assertEquals(List.of("alex", "steve"), vars.keys("coins"));
		assertEquals(List.of("bank", "wallet"), vars.keys("coins.alex"));
		assertEquals(List.of(), vars.keys("coins.steve"));
		assertTrue(vars.has("coins"));
		assertTrue(vars.has("coins.steve"));

		vars.delete("coins");
		assertFalse(vars.has("coins"));
		assertFalse(vars.has("coins.alex.bank"));
		assertEquals(4, vars.getInt("coinsold"));
		assertEquals(5, vars.getInt("coins-old"));
	}

	@Test
	void aNameCanHaveAValueAndMoreBelow() {
		vars.set("home", 1);
		vars.set("home.steve.x", 2);
		vars.set("home.steve", 3);
		vars.add("home", 4);
		assertEquals(5, vars.getInt("home"));
		assertEquals(3, vars.getInt("home.steve"));
		assertEquals(2, vars.getInt("home.steve.x"));
		assertEquals(List.of("steve"), vars.keys("home"));
		vars.set("home", null);
		assertFalse(vars.has("home"));
		assertFalse(vars.has("home.steve.x"));
	}

	@Test
	void everyPlayerHasTheirOwn() {
		PlayerVariables of = vars.of(steve);
		of.set("coins", 5);
		of.set("notes.shopping", "milk");
		of.set("-joined", steve);
		vars.set("coins", 100);
		assertEquals(5, of.getInt("coins"));
		assertEquals("milk", of.getString("notes.shopping"));
		assertEquals(List.of("shopping"), of.keys("notes"));
		assertSame(steve, of.get("-joined", Player.class));
		assertTrue(of.has("coins"));
		assertFalse(vars.of(alex).has("coins"));
		assertEquals(7, vars.of(alex).getInt("coins", 7));

		// These are the names that scripts used before, so they still find what they saved.
		String id = steve.getUniqueId().toString();
		assertEquals(5, vars.getInt("coins." + id));
		assertEquals("milk", vars.getString("notes." + id + ".shopping"));
		assertSame(steve, vars.get("-joined." + id));
		assertFalse(vars.saveToString().contains("joined"));

		of.delete("notes");
		assertFalse(of.has("notes.shopping"));
		vars.of(alex).add("coins", 3);
		vars.delete("coins");
		assertFalse(of.has("coins") || vars.of(alex).has("coins"), "this is how to reset it for everyone");
	}

	@Test
	void aPlayersVariablesWorkTheSame() {
		PlayerVariables of = vars.of(steve);
		of.set("number", 2.5);
		of.set("flag", true);
		of.set("list", List.of("a"));
		of.set("place", new Location(null, 1, 2, 3));
		assertEquals(2.5, of.getDouble("number"));
		assertEquals(2, of.getLong("number"));
		assertTrue(of.getBoolean("flag"));
		assertEquals(List.of("a"), of.getList("list"));
		assertEquals(new Location(null, 1, 2, 3), of.getLocation("place"));
		assertNull(of.getItemStack("item"));
		assertEquals(1, of.add("kills", 1));
		assertEquals(1.5, of.add("kills", 0.5));
		of.set("kills", null);
		assertNull(of.get("kills"));
		assertEquals("Variable 'list." + steve.getUniqueId() + "' holds a list, not a number.", messageOf(() -> of.getInt("list")));
		for (String name : List.of("", ".a", "a.", "a..b", ".")) {
			assertEquals("'" + name + "' isn't a variable name. Put something before and after every dot.",
					messageOf(() -> of.set(name, 1)));
		}
	}

	@Test
	void topPlayersHaveTheHighestNumbers() {
		List<Player> players = Stream.of("a", "b", "c", "d").map(name -> FakeSender.player(name).player()).toList();
		List<Number> kills = List.of(3, 9_007_199_254_740_993L, 9_007_199_254_740_992L, 3.5);
		for (int i = 0; i < 4; i++) {
			vars.of(players.get(i)).set("kills", kills.get(i));
			vars.of(players.get(i)).set("best.time", i);
		}
		// None of these is a player with a number.
		vars.set("kills", 50);
		vars.set("kills.steve", 60);
		vars.set("kills.1-1-1-1-1", 70);
		vars.of(steve).set("kills", "many");
		vars.of(alex).set("kills.today", 80);
		assertEquals(List.of(top(1, players.get(1), kills.get(1)), top(2, players.get(2), kills.get(2)), top(3, players.get(3), 3.5)),
				vars.top("kills", 3));
		assertEquals(top(4, players.get(0), 3), vars.top("kills", 10).getLast());
		assertEquals(4, vars.top("kills", 10).size());
		assertEquals(List.of(top(1, players.get(3), 3)), vars.top("best.time", 1));
		assertEquals(List.of(), vars.top("deaths", 10));
	}

	private static TopPlayer top(int place, Player player, Number value) {
		return new TopPlayer(place, player.getUniqueId(), value);
	}

	@Test
	void changingAReadValueDoesNotChangeTheVariable() {
		List<String> names = new ArrayList<>(List.of("steve"));
		vars.set("names", names);
		names.add("alex");
		assertEquals(List.of("steve"), vars.getList("names"));
		vars.getList("names").add("herobrine");
		assertEquals(List.of("steve"), vars.getList("names"));

		vars.set("spot", new Location(null, 1, 2, 3));
		vars.getLocation("spot").add(5, 5, 5);
		assertEquals(new Location(null, 1, 2, 3), vars.getLocation("spot"));
	}

	@Test
	void memoryNamesTakeAnythingSavedNamesDoNot() {
		Random dice = new Random();
		vars.set("-dice", dice);
		assertSame(dice, vars.get("-dice"));
		assertSame(dice, vars.get("-dice", Random.class));

		assertEquals("Can't save a Random in variable 'dice'. Save numbers, text, true/false, lists, maps, records, enums, ids,"
				+ " players, times or Bukkit types like Location and ItemStack, or start the name with - to keep it in memory only.",
				messageOf(() -> vars.set("dice", dice)));
		assertTrue(messageOf(() -> vars.set("all", List.of("x", dice))).startsWith("Can't save a Random in variable 'all'"));
		assertTrue(messageOf(() -> vars.set("all", Map.of(dice, 1))).startsWith("Can't save a Random in variable 'all'"));
		assertTrue(messageOf(() -> vars.set("all", new Box(dice))).startsWith("Can't save a Random in variable 'all'"));
		assertFalse(vars.has("dice") || vars.has("all"));
	}

	private record Box(Object thing) {}

	enum Rank {
		GUEST,
		VIP {
			@Override
			boolean isSpecial() {
				return true;
			}
		};

		boolean isSpecial() {
			return false;
		}
	}

	@Test
	void idsAndTimesAndConstantsAreSavedAsText() throws IOException {
		UUID id = UUID.randomUUID();
		Instant now = Instant.now();
		Map<Class<?>, Object> values = new LinkedHashMap<>();
		values.put(UUID.class, id);
		values.put(Instant.class, now);
		values.put(Duration.class, Duration.ofMillis(90_061_001));
		values.put(LocalDate.class, LocalDate.of(2026, 12, 25));
		values.put(LocalTime.class, LocalTime.of(20, 0));
		values.put(LocalDateTime.class, LocalDateTime.of(2026, 12, 25, 20, 0, 5));
		values.put(ZonedDateTime.class, ZonedDateTime.of(2026, 12, 25, 20, 0, 5, 0, ZoneId.of("Europe/Brussels")));
		values.put(Material.class, Material.STONE);
		values.put(GameMode.class, GameMode.CREATIVE);
		values.put(DayOfWeek.class, DayOfWeek.FRIDAY);
		values.put(Rank.class, Rank.VIP);
		values.put(Component.class, Component.text("Hi", NamedTextColor.RED));
		values.forEach((type, value) -> vars.set("values." + type.getSimpleName(), value));
		vars.save(folder.resolve("variables.yml"));
		Variables loaded = load(folder.resolve("variables.yml"));
		values.forEach((type, value) -> assertEquals(value, loaded.get("values." + type.getSimpleName(), type)));

		assertEquals(id.toString(), loaded.get("values.UUID"));
		assertEquals(id.toString(), loaded.getString("values.UUID"));
		assertEquals("VIP", loaded.getString("values.Rank"));
		assertEquals("<red>Hi", loaded.getString("values.Component"));
		assertNull(loaded.get("none", UUID.class));
	}

	@Test
	void playersMobsAndWorldsAreSavedByIdOrName() {
		vars.set("winner", steve);
		assertEquals(steve.getUniqueId(), vars.get("winner", UUID.class));
		FakeEntity cow = new FakeEntity(Cow.class, new Location(null, 0, 0, 0));
		vars.set("pet", cow.entity());
		assertEquals(cow.entity().getUniqueId(), vars.get("pet", UUID.class));
		FakeWorld arena = new FakeWorld("arena");
		vars.set("world", arena.world());
		assertEquals("arena", vars.getString("world"));
		vars.set("winners", List.of(steve, alex));
		assertEquals(List.of(steve.getUniqueId(), alex.getUniqueId()), vars.getList("winners", UUID.class));
	}

	private record Warp(String name, Location place, UUID owner, int uses, Rank rank) {}

	private record Shop(Warp warp, List<Warp> others, Map<Material, Double> prices, Set<UUID> banned, long[] sales, char letter, Object extra) {}

	@Test
	void recordsAreSavedWithTheirParts() throws IOException {
		UUID id = UUID.randomUUID();
		Warp spawn = new Warp("Spawn", new Location(null, 1, 2, 3), id, 5, Rank.VIP);
		Warp mine = new Warp("Mine", null, null, 0, null);
		vars.set("warps.spawn", spawn);
		Map<Material, Double> prices = Map.of(Material.STONE, 0.5, Material.DIRT, 2.0);
		vars.set("shop", new Shop(mine, List.of(spawn, mine), prices, Set.of(id), new long[] {1, 3_000_000_000L}, 'x', "more"));
		vars.save(folder.resolve("variables.yml"));

		Variables loaded = load(folder.resolve("variables.yml"));
		assertEquals(spawn, loaded.get("warps.spawn", Warp.class));
		Shop shop = loaded.get("shop", Shop.class);
		assertEquals(mine, shop.warp());
		assertEquals(List.of(spawn, mine), shop.others());
		assertEquals(prices, shop.prices());
		assertEquals(Set.of(id), shop.banned());
		assertArrayEquals(new long[] {1, 3_000_000_000L}, shop.sales());
		assertEquals('x', shop.letter());
		assertEquals("more", shop.extra());
		assertEquals("Spawn", ((Map<?, ?>) loaded.get("warps.spawn")).get("name"));
		shop.others().clear();
		assertEquals(2, loaded.get("shop", Shop.class).others().size());
	}

	private record OldKit(String name, int price, boolean free) {}

	private record NewKit(long price, String name, List<String> items, double weight, Rank rank) {}

	@Test
	void aRecordCanGetOtherPartsLater() {
		vars.set("kit", new OldKit("Starter", 5, true));
		assertEquals(new NewKit(5, "Starter", null, 0, null), vars.get("kit", NewKit.class));
	}

	private record Copy(String name, Rank rank, Copy inside) {}

	private record SameCopy(String name, Rank rank, SameCopy inside) {}

	@Test
	void recordsInMemoryFitTheNewClassAfterAReload() {
		Copy old = new Copy("a", Rank.VIP, new Copy("b", null, null));
		vars.set("-copy", old);
		assertSame(old, vars.get("-copy", Copy.class));
		assertEquals(new SameCopy("a", Rank.VIP, new SameCopy("b", null, null)), vars.get("-copy", SameCopy.class));
		vars.set("-list", List.of(old));
		assertEquals("b", vars.getList("-list", SameCopy.class).getFirst().inside().name());
	}

	private record Picky(int amount) {
		Picky {
			if (amount < 1) throw new IllegalArgumentException("Too few: " + amount);
		}
	}

	@Test
	void whatDoesNotFitTheTypeIsExplained() {
		vars.set("mode", "survivall");
		vars.set("text", "hi");
		vars.set("number", 5);
		vars.set("map", Map.of("amount", 0));
		vars.set("kit", Map.of("name", 5));
		vars.set("list", List.of(1, "x"));
		assertEquals("Variable 'mode' holds \"survivall\", and that isn't a GameMode.", messageOf(() -> vars.get("mode", GameMode.class)));
		assertEquals("Variable 'text' holds \"hi\", and that isn't a UUID.", messageOf(() -> vars.get("text", UUID.class)));
		assertEquals("Variable 'text' holds \"hi\", and that isn't an Instant.", messageOf(() -> vars.get("text", Instant.class)));
		assertEquals("Variable 'text' holds text, not an OldKit.", messageOf(() -> vars.get("text", OldKit.class)));
		assertEquals("Variable 'number' holds a number, not a UUID.", messageOf(() -> vars.get("number", UUID.class)));
		assertEquals("Variable 'kit' holds a number, not text.", messageOf(() -> vars.get("kit", OldKit.class)));
		assertEquals("Variable 'list' holds text, not a number.", messageOf(() -> vars.getList("list", Integer.class)));
		assertEquals("Too few: 0", messageOf(() -> vars.get("map", Picky.class)));
	}

	@Test
	void listsAndMapsCanHaveAType() {
		vars.set("days", List.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY));
		List<DayOfWeek> days = vars.getList("days", DayOfWeek.class);
		assertEquals(List.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), days);
		days.add(DayOfWeek.SUNDAY);
		vars.set("days", days);
		assertEquals(List.of("MONDAY", "FRIDAY", "SUNDAY"), vars.getList("days"));
		assertEquals(List.of(), vars.getList("none", DayOfWeek.class));

		vars.set("prices", Map.of(Material.STONE, 1, Material.DIRT, 2.5));
		Map<Material, Double> prices = vars.getMap("prices", Material.class, Double.class);
		assertEquals(Map.of(Material.STONE, 1.0, Material.DIRT, 2.5), prices);
		prices.put(Material.SAND, 3.0);
		vars.set("prices", prices);
		assertEquals(3, vars.getMap("prices", String.class, Number.class).size());
		assertEquals(Map.of(), vars.getMap("none", Material.class, Double.class));
		assertEquals("Variable 'days' holds a list, not a map.", messageOf(() -> vars.getMap("days", String.class, String.class)));
		assertEquals(Set.of("MONDAY", "FRIDAY", "SUNDAY"), vars.get("days", Set.class));
	}

	@Test
	void arraysAreSavedAsLists() {
		vars.set("speeds", new Vector[] {new Vector(1, 2, 3), null});
		assertEquals(Arrays.asList(new Vector(1, 2, 3), null), vars.getList("speeds"));
		assertArrayEquals(new Vector[] {new Vector(1, 2, 3), null}, vars.get("speeds", Vector[].class));
		vars.set("numbers", new int[] {1, 2});
		assertArrayEquals(new int[] {1, 2}, vars.get("numbers", int[].class));
	}

	@Test
	void aBlockIsSavedAsItsPlace() {
		FakeWorld world = new FakeWorld("world");
		vars.set("-chest", world.at(1, 2, 3));
		assertEquals(world.block(1, 2, 3), vars.get("-chest", Block.class));
	}

	@Test
	void refusesTypesThatCouldNotBeReadBack() {
		// As if a script made it: it comes from another class loader than Bukkit's own types.
		Object foreign = Proxy.newProxyInstance(new ClassLoader(getClass().getClassLoader()) {},
				new Class<?>[] {ConfigurationSerializable.class}, (proxy, method, args) -> Map.of());
		assertThrows(IllegalArgumentException.class, () -> vars.set("thing", foreign));
	}

	@Test
	void addCounts() {
		assertEquals(1, vars.add("kills", 1));
		assertEquals(3, vars.add("kills", 2));
		assertEquals(3, vars.get("kills"));
		assertEquals(3.5, vars.add("kills", 0.5));
		assertEquals(4, vars.add("kills", 1));
		assertEquals(4.5, vars.getDouble("kills"));
		vars.set("name", "steve");
		assertEquals("Variable 'name' holds text, not a number.", messageOf(() -> vars.add("name", 1)));
		assertEquals("steve", vars.getString("name"));
	}

	@Test
	void savesAndLoadsAgain() throws IOException {
		Path file = folder.resolve("data/variables.yml");
		vars.set("coins.steve", 10);
		vars.set("big", 3_000_000_000L);
		vars.set("ratio", 0.1f);
		vars.set("flag", false);
		vars.set("list", Arrays.asList("a", 2, null, List.of(3)));
		vars.set("set", new LinkedHashSet<>(List.of("one", "two")));
		vars.set("map", Map.of("a.b", 1, 2, "two"));
		vars.set("spot", new Location(null, 1.5, 2, 3, 90, 0));
		vars.set("speed", List.of(new Vector(1, 2, 3)));
		vars.set("x".repeat(300), "long name");
		vars.set("no lists", List.of());
		vars.save(file);

		Variables loaded = load(file);
		assertEquals(10, loaded.getInt("coins.steve"));
		assertEquals(List.of("steve"), loaded.keys("coins"));
		assertEquals(3_000_000_000L, loaded.getLong("big"));
		assertEquals(0.1, loaded.getDouble("ratio"));
		assertEquals(false, loaded.get("flag"));
		assertEquals(Arrays.asList("a", 2, null, List.of(3)), loaded.getList("list"));
		assertEquals(List.of("one", "two"), loaded.getList("set"));
		assertEquals(Map.of("a.b", 1, 2, "two"), loaded.get("map"));
		assertEquals(new Location(null, 1.5, 2, 3, 90, 0), loaded.getLocation("spot"));
		assertEquals(List.of(new Vector(1, 2, 3)), loaded.getList("speed"));
		assertEquals("long name", loaded.getString("x".repeat(300)));
		assertEquals(vars.saveToString(), loaded.saveToString());
		assertEquals(List.of(file), filesIn(file.getParent()));
	}

	@Test
	void textStaysText() throws IOException {
		List<String> texts = List.of("true", "no", "123", "0x1F", "1e3", "2024-01-01", "null", "~", "", " x ", "a: b", "- a",
				"two\nlines\r\n", "§cred", "\u0007\u0000", "😀", "=", "<<", "#x", "'\"", "\t", "*a", "&b", "!c");
		for (String text : texts) {
			vars.set("list", texts);
			vars.set("value", text);
			vars.set("names.<<" + text.replace(".", ""), text);
			vars.save(folder.resolve("variables.yml"));
			Variables loaded = load(folder.resolve("variables.yml"));
			assertEquals(texts, loaded.getList("list"));
			assertEquals(text, loaded.getString("value"));
			assertEquals(text, loaded.getString("names.<<" + text.replace(".", "")));
			vars.delete("names");
		}
	}

	@Test
	void unreadableValuesAreKept() throws IOException {
		Path file = folder.resolve("variables.yml");
		// Without a server there are no worlds, just like when another plugin loads its worlds later.
		Files.writeString(file, """
				home:
				  ==: org.bukkit.Location
				  world: later
				  x: 1.0
				  y: 2.0
				  z: 3.0
				thing:
				  ==: gone.Type
				  size: 3
				coins: 5
				""");
		Variables loaded = load(file);
		assertEquals(5, loaded.getInt("coins"));
		assertNull(loaded.getLocation("home"));
		assertTrue(loaded.has("home"));
		loaded.set("coins", 6);
		loaded.save(file);
		String text = Files.readString(file);
		assertTrue(text.contains("world: later") && text.contains("gone.Type") && text.contains("size: 3"), text);
	}

	@Test
	void memoryNamesAreNeverSaved() {
		vars.set("-session.steve", new Object());
		vars.set("kept", 1);
		vars.set("kept-too.-x", 2);
		String text = vars.saveToString();
		assertFalse(text.contains("session"), text);
		assertTrue(text.contains("kept: 1") && text.contains("kept-too.-x: 2"), text);
	}

	@Test
	void onlySavedNamesNeedSaving() throws IOException {
		assertFalse(vars.isDirty());
		vars.set("-a", 1);
		vars.delete("-a");
		vars.delete("nothing");
		assertFalse(vars.isDirty());
		vars.set("a", 1);
		assertTrue(vars.isDirty());
		vars.save(folder.resolve("variables.yml"));
		assertFalse(vars.isDirty());
		vars.set("a", 1);
		assertFalse(vars.isDirty(), "it's the same value");
		vars.delete("a");
		assertTrue(vars.isDirty());
	}

	@Test
	void failedSaveKeepsTheOldFileAndTriesAgain() throws IOException {
		Path file = folder.resolve("variables.yml");
		vars.set("a", 1);
		vars.save(file);
		vars.set("a", 2);
		// A folder in the way of the temporary file.
		Files.createDirectories(folder.resolve("variables.yml.tmp/x"));
		assertThrows(IOException.class, () -> vars.save(file));
		assertTrue(vars.isDirty());
		assertEquals(1, load(file).getInt("a"));
	}

	@Test
	void missingFileIsFine() throws IOException {
		Variables loaded = load(folder.resolve("none.yml"));
		assertFalse(loaded.isDirty());
		assertEquals(List.of(), filesIn(folder));
	}

	@Test
	void brokenFileIsKeptAside() throws IOException {
		for (byte[] broken : List.of("a: [1, 2".getBytes(), "just text".getBytes(), new byte[] {'a', ':', ' ', (byte) 0xC3, 0x28})) {
			Path file = folder.resolve("variables.yml");
			Files.write(file, broken);
			List<String> warnings = new ArrayList<>();
			Variables loaded = new Variables();
			loaded.load(file, warnings::add);

			assertEquals(1, warnings.size());
			Path copy = filesIn(folder).stream().filter(path -> !path.equals(file)).findFirst().orElseThrow();
			assertTrue(copy.getFileName().toString().matches("variables\\.yml\\.broken-\\d+"), copy.toString());
			assertTrue(warnings.getFirst().contains(copy.getFileName().toString()), warnings.getFirst());
			assertEquals(-1, Arrays.mismatch(broken, Files.readAllBytes(copy)));
			loaded.set("a", 1);
			loaded.save(file);
			assertEquals(1, load(file).getInt("a"));
			Files.delete(copy);
		}
	}

	@Test
	void badNamesAreRejected() {
		for (String name : List.of("", ".a", "a.", "a..b", ".")) {
			assertEquals("'" + name + "' isn't a variable name. Put something before and after every dot.",
					messageOf(() -> vars.set(name, 1)));
			assertThrows(IllegalArgumentException.class, () -> vars.get(name));
			assertThrows(IllegalArgumentException.class, () -> vars.keys(name));
			assertThrows(IllegalArgumentException.class, () -> vars.delete(name));
		}
	}

	private static Variables load(Path file) throws IOException {
		Variables loaded = new Variables();
		loaded.load(file, warning -> fail("Unexpected warning: " + warning));
		return loaded;
	}

	private static List<Path> filesIn(Path folder) throws IOException {
		try (Stream<Path> files = Files.list(folder)) {
			return files.sorted().toList();
		}
	}

	private static String messageOf(org.junit.jupiter.api.function.Executable code) {
		return assertThrows(RuntimeException.class, code).getMessage();
	}
}
