package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.scriptjava.internal.ScriptClassLoader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Biome;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Biomes that scripts made up, and the files that the server reads them from. */
class BiomeTest extends RunningScriptTest {
	private static final NamespacedKey MOON = new NamespacedKey("script.java", "moon");
	/** The parts of the real one that matter here, from Minecraft 26.2. */
	private static final String OLD_PLAINS = """
			{"attributes": {"minecraft:visual/sky_color": "#78a7ff"}, "carvers": ["minecraft:cave"], "downfall": 0.4,
			"effects": {"water_color": "#3f76e4"}, "features": [[], ["minecraft:lake_lava_surface"]], "has_precipitation": true,
			"spawn_costs": {"minecraft:enderman": {"charge": 1.0, "energy_budget": 0.12}},
			"spawners": {"ambient": [{"type": "minecraft:bat", "maxCount": 8, "minCount": 8, "weight": 10}], "creature": [], "monster": []},
			"temperature": 0.8}""";
	/** And from 26.3. */
	private static final String PLAINS = """
			{"attributes": {"minecraft:gameplay/natural_mob_spawns": {"argument": {"spawn_costs": {}, "spawns_by_category":
			{"ambient": [{"type": "minecraft:bat", "count": 8, "weight": 10}]}}, "modifier": "overlay"},
			"minecraft:visual/sky_color": "#78a7ff"}, "carvers": ["minecraft:cave"], "downfall": 0.4,
			"effects": {"water_color": "#3f76e4"}, "features": [], "has_precipitation": true, "temperature": 0.8}""";

	private ScriptRuntime other;
	private ScriptBiome moon;

	@BeforeEach
	void setUpServer() {
		platform.levelFolder = settingsFolder.resolve("world");
		setVersion(107, OLD_PLAINS);
		platform.gameFiles.put("data/minecraft/worldgen/biome/frozen_ocean.json", """
				{"effects": {"water_color": "#3938c9"}, "has_precipitation": true, "temperature": 0.0, "temperature_modifier": "frozen"}""");
		other = new ScriptRuntime("Other", "Other.java", platform, reporter, new ScriptClassLoader(Map.of(), getClass().getClassLoader()),
				new SettingsFolder(settingsFolder).of("Other"));
	}

	private void setVersion(int format, String plains) {
		platform.gameFiles.put("version.json", "{\"id\": \"26.x\", \"pack_version\": {\"data_major\": " + format + ", \"data_minor\": 1}}");
		platform.gameFiles.put("data/minecraft/worldgen/biome/plains.json", plains);
	}

	@AfterEach
	void close() {
		runtime.close();
		other.close();
	}

	private void startWithMoon() throws Throwable {
		start(script -> moon = script.customBiome("Moon"));
	}

	private Path pack() {
		return platform.levelFolder.resolve("datapacks").resolve("script.java");
	}

	private Path file(int format, String name) {
		return pack().resolve("format-" + format + "/data/script.java/worldgen/biome/" + name + ".json");
	}

	/** What's in the file for the server. */
	private JsonObject saved(int format) throws IOException {
		moon.save();
		return JsonParser.parseString(Files.readString(file(format, "moon"))).getAsJsonObject();
	}

	private String attribute(String name) throws IOException {
		return saved(107).getAsJsonObject("attributes").get("minecraft:" + name).toString();
	}

	private static String messageOf(Class<? extends Throwable> type, org.junit.jupiter.api.function.Executable code) {
		return assertThrows(type, code).getMessage();
	}

	@Test
	void aNewOneNeedsOneRestart() throws Throwable {
		start(script -> moon = script.customBiome("Moon").sky("#000000"));
		assertEquals("""
				{
				  "pack": {
				    "description": "The biomes of your scripts",
				    "min_format": 107,
				    "max_format": 9999
				  },
				  "overlays": {
				    "entries": [
				      {
				        "directory": "format-107",
				        "min_format": 107,
				        "max_format": 107
				      }
				    ]
				  }
				}""", Files.readString(pack().resolve("pack.mcmeta")));
		assertEquals("\"#000000\"", attribute("visual/sky_color"));
		assertEquals(List.of("[Test] The server needs a restart before it knows the biome 'moon'."), platform.logged());
		assertFalse(moon.isReady());
		assertEquals("The server needs a restart before it knows the biome 'moon'. After that, this works.",
				messageOf(IllegalStateException.class, moon::biome));

		platform.logs.clear();
		Biome known = FakeRegistries.biome("script.java:moon");
		platform.biomes.put(MOON, known);
		runtime.close();
		setUpRuntime();
		start(script -> moon = script.customBiome("moon").sky("#000000"));
		assertEquals(List.of(), platform.logged());
		assertTrue(moon.isReady());
		assertSame(known, moon.biome());
		assertEquals(List.of("moon"), runtime.parts().get("Biomes"));

		// With another look, the server has to read it again.
		runtime.close();
		setUpRuntime();
		start(script -> moon = script.customBiome("moon").sky("#111111"));
		assertEquals(List.of("[Test] The biome 'moon' looks different after the next restart."), platform.logged());
	}

	@Test
	void oneThatComesLaterIsWrittenInTheNextTick() throws Throwable {
		start(_ -> {});
		assertFalse(Files.exists(pack()));
		moon = new TestScriptAccess(runtime).customBiome("moon");
		moon.dry();
		platform.tick(1);
		assertFalse(JsonParser.parseString(Files.readString(file(107, "moon"))).getAsJsonObject().get("has_precipitation").getAsBoolean());
	}

	private record TestScriptAccess(ScriptRuntime runtime) {
		ScriptBiome customBiome(String name) {
			return runtime.customBiome(name);
		}
	}

	@Test
	void whatIsNotSaidStaysLikeInThePlains() throws Throwable {
		startWithMoon();
		assertEquals(JsonParser.parseString(OLD_PLAINS), saved(107));
		moon.like(Biome.FROZEN_OCEAN);
		assertEquals("#3938c9", saved(107).getAsJsonObject("effects").get("water_color").getAsString());
		assertEquals("A biome can only be like one of Minecraft itself, and other:hills isn't one.",
				messageOf(IllegalArgumentException.class, () -> moon.like(FakeRegistries.biome("other:hills"))));
		assertEquals("A biome can only be like one of Minecraft itself, and minecraft:unknown isn't one.",
				messageOf(IllegalArgumentException.class, () -> moon.like(FakeRegistries.biome("minecraft:unknown"))));
	}

	@Test
	void itHasItsOwnColors() throws Throwable {
		startWithMoon();
		assertSame(moon, moon.sky("dark_purple").fog("#0A0A10").clouds("#ff5555").light("white").glow("#303030").stars().brightness(30)
				.water("#336699").grass("green").leaves("#123456"));
		assertEquals("\"#aa00aa\"", attribute("visual/sky_color"));
		assertEquals("\"#0a0a10\"", attribute("visual/fog_color"));
		assertEquals("\"#ccff5555\"", attribute("visual/cloud_color"));
		assertEquals("\"#ffffff\"", attribute("visual/sky_light_color"));
		assertEquals("\"#303030\"", attribute("visual/ambient_light_color"));
		assertEquals("1", attribute("visual/star_brightness"));
		assertEquals("0.3", attribute("visual/sky_light_factor"));
		assertEquals("\"#112233\"", attribute("visual/water_fog_color"));
		assertEquals("{\"water_color\":\"#336699\",\"grass_color\":\"#55ff55\",\"foliage_color\":\"#123456\",\"dry_foliage_color\":\"#123456\"}",
				saved(107).get("effects").toString());
		assertFalse(saved(107).getAsJsonObject("attributes").has("minecraft:visual/fog_end_distance"));
		moon.noClouds();
		assertEquals("\"#00000000\"", attribute("visual/cloud_color"));

		for (String wrong : List.of("purpel", "#12345", "#zzzzzz", "")) {
			assertEquals("'" + wrong + "' isn't a color. Write it like \"#3b1c78\" or \"dark_purple\".",
					messageOf(IllegalArgumentException.class, () -> moon.sky(wrong)));
		}
		assertEquals("It has to be between 0 and 100 percent.", messageOf(IllegalArgumentException.class, () -> moon.brightness(101)));
	}

	@Test
	void fogCanBeThick() throws Throwable {
		startWithMoon();
		moon.fog("gray", 40);
		assertEquals("\"#aaaaaa\"", attribute("visual/fog_color"));
		assertEquals("0", attribute("visual/fog_start_distance"));
		for (String end : List.of("fog", "sky_fog", "cloud_fog")) assertEquals("40.0", attribute("visual/" + end + "_end_distance"));
		assertEquals("It has to be more than 0 blocks.", messageOf(IllegalArgumentException.class, () -> moon.fog("gray", 0)));
	}

	@Test
	void thingsFloatAndSound() throws Throwable {
		startWithMoon();
		moon.particles(Particle.ASH, 1).particles("#ff0000", 0.5).sound(Sound.AMBIENT_WARPED_FOREST_LOOP).music(Sound.MUSIC_END);
		assertEquals("[{\"particle\":{\"type\":\"minecraft:ash\"},\"probability\":0.01},"
				+ "{\"particle\":{\"type\":\"minecraft:dust\",\"color\":16711680,\"scale\":1},\"probability\":0.005}]", attribute("visual/ambient_particles"));
		assertEquals("{\"loop\":\"minecraft:ambient.warped_forest.loop\",\"mood\":{\"sound\":\"minecraft:ambient.cave\",\"tick_delay\":6000,"
				+ "\"block_search_extent\":8,\"offset\":2}}", attribute("audio/ambient_sounds"));
		assertEquals("{\"default\":{\"sound\":\"minecraft:music.end\",\"min_delay\":600,\"max_delay\":1800,\"replace_current_music\":true}}",
				attribute("audio/background_music"));
		assertEquals("Particle.DUST needs more than its name. For colored dust, write particles(\"#ff5555\", 1).",
				messageOf(IllegalArgumentException.class, () -> moon.particles(Particle.DUST, 1)));
	}

	@Test
	void itHasItsOwnWeather() throws Throwable {
		startWithMoon();
		moon.snow();
		assertEquals(0, saved(107).get("temperature").getAsDouble());
		assertTrue(saved(107).get("has_precipitation").getAsBoolean());
		moon.dry();
		assertEquals(0.8, saved(107).get("temperature").getAsDouble());
		assertFalse(saved(107).get("has_precipitation").getAsBoolean());
		moon.rain();
		assertEquals(0.8, saved(107).get("temperature").getAsDouble());
		assertTrue(saved(107).get("has_precipitation").getAsBoolean());
		moon.like(Biome.FROZEN_OCEAN);
		assertEquals(0.8, saved(107).get("temperature").getAsDouble());
		assertFalse(saved(107).has("temperature_modifier"));
	}

	@Test
	void onlyTheMobsThatAreSaidAppear() throws Throwable {
		startWithMoon();
		moon.mobs(EntityType.HUSK, EntityType.SHEEP, EntityType.ZOMBIE);
		assertEquals("{\"ambient\":[],\"creature\":[{\"type\":\"minecraft:sheep\",\"minCount\":1,\"maxCount\":4,\"weight\":10}],"
				+ "\"monster\":[{\"type\":\"minecraft:husk\",\"minCount\":1,\"maxCount\":4,\"weight\":10},"
				+ "{\"type\":\"minecraft:zombie\",\"minCount\":1,\"maxCount\":4,\"weight\":10}]}", saved(107).get("spawners").toString());
		assertEquals("{}", saved(107).get("spawn_costs").toString());
		moon.noMobs();
		assertEquals("{\"ambient\":[],\"creature\":[],\"monster\":[]}", saved(107).get("spawners").toString());

		assertEquals("EntityType.VILLAGER never appears by itself. Only animals and monsters do.",
				messageOf(IllegalArgumentException.class, () -> moon.mobs(EntityType.VILLAGER)));
		assertEquals("Which mobs? When there should be none, write noMobs().", messageOf(IllegalArgumentException.class, () -> moon.mobs()));
	}

	@Test
	void newerVersionsHaveTheMobsInAnotherPlace() throws Throwable {
		setVersion(121, PLAINS);
		startWithMoon();
		assertEquals(JsonParser.parseString(PLAINS), saved(121));
		moon.mobs(EntityType.HUSK);
		assertEquals("{\"argument\":{\"spawn_costs\":{},\"spawns_by_category\":{\"monster\":[{\"type\":\"minecraft:husk\","
				+ "\"count\":{\"type\":\"minecraft:uniform\",\"min_inclusive\":1,\"max_inclusive\":4},\"weight\":10}]}},\"modifier\":\"overlay\"}",
				saved(121).getAsJsonObject("attributes").get("minecraft:gameplay/natural_mob_spawns").toString());
		assertFalse(saved(121).has("spawners"));
		assertFalse(saved(121).has("spawn_costs"));
	}

	@Test
	void anotherVersionOfMinecraftGetsNewFiles() throws Throwable {
		startWithMoon();
		assertTrue(Files.exists(file(107, "moon")));
		runtime.close();
		// The old ones could keep it from starting, and it ignores them.
		setVersion(121, PLAINS);
		setUpRuntime();
		startWithMoon();
		assertTrue(Files.exists(file(121, "moon")));
		assertFalse(Files.exists(pack().resolve("format-107")));
		String about = Files.readString(pack().resolve("pack.mcmeta"));
		assertTrue(about.contains("\"directory\": \"format-121\"") && !about.contains("107"), about);
	}

	@Test
	void oneRestartIsEnoughForAll() throws Throwable {
		String[] message = {null};
		start(script -> {
			Terrain sea = script.terrain().biome(script.customBiome("sea"));
			Terrain land = script.terrain().biome(script.customBiome("land"));
			message[0] = messageOf(IllegalStateException.class, () -> script.terrain(sea, land).generator());
		});
		assertEquals("The server needs a restart before it knows the biome 'sea'. After that, this works.", message[0]);
		assertTrue(Files.exists(file(107, "sea")) && Files.exists(file(107, "land")));
	}

	@Test
	void terrainTakesTheNewestOne() throws Throwable {
		Biome known = FakeRegistries.biome("script.java:moon");
		platform.biomes.put(MOON, known);
		startWithMoon();
		TestScript script = start(runtime, _ -> {});
		Biome hills = Biome.WINDSWEPT_HILLS;
		assertSame(known, script.terrain().biome(moon).generator().getDefaultBiomeProvider(null).getBiome(null, 0, 0, 0));
		assertSame(known, script.terrain().biome(hills).biome(moon).generator().getDefaultBiomeProvider(null).getBiome(null, 0, 0, 0));
		assertSame(hills, script.terrain().biome(moon).biome(hills).generator().getDefaultBiomeProvider(null).getBiome(null, 0, 0, 0));
	}

	@Test
	void itSaysWhenTheServerIgnoresIt() throws Throwable {
		startWithMoon();
		platform.startMillis = Files.getLastModifiedTime(file(107, "moon")).toMillis() + 5000;
		assertEquals("The server didn't load the biome 'moon' when it started. Is its data pack turned off? "
				+ "Use /datapack enable \"file/script.java\", and restart the server.", messageOf(IllegalStateException.class, moon::biome));
	}

	@Test
	void namesAreForOneScript() throws Throwable {
		startWithMoon();
		ScriptBiome first = moon;
		start(other, script -> {
			assertEquals("Another script already has a biome with the name 'moon'. Take another name for this one.",
					messageOf(IllegalStateException.class, () -> script.customBiome("MOON")));
			assertEquals("'my moon' can't be the name of a biome. Use letters, numbers, - and _, like \"moon\".",
					messageOf(IllegalArgumentException.class, () -> script.customBiome("my moon")));
		});
		runtime.close();
		moon = other.customBiome("moon");
		assertNotSame(first, moon);
	}

	@Test
	void areasCanGetAnotherBiome() throws Throwable {
		FakeWorld world = new FakeWorld("world");
		Biome swamp = Biome.SWAMP;
		TestScript script = start(_ -> {});
		Area area = script.area(world.world(), 14, 60, -2, 17, 67, 1);
		area.biome(swamp);
		assertSame(swamp, world.biomeAt(14, 60, -2));
		assertSame(swamp, world.biomeAt(17, 67, 1));
		// Whole boxes of 4 by 4 by 4 blocks
		assertSame(swamp, world.biomeAt(12, 60, -4));
		assertSame(swamp, world.biomeAt(19, 67, 3));
		assertSame(Biome.PLAINS, world.biomeAt(11, 60, 0));
		assertSame(Biome.PLAINS, world.biomeAt(20, 60, 0));
		assertSame(Biome.PLAINS, world.biomeAt(14, 68, 0));
		assertSame(Biome.PLAINS, world.biomeAt(14, 59, 0));
		assertEquals(2 * 2 * 2, world.biomes.size());
		assertEquals(Set.of("0 -1", "0 0", "1 -1", "1 0"), Set.copyOf(world.refreshed));

		// Nothing is sent when it's like that already.
		world.refreshed.clear();
		area.biome(swamp);
		assertEquals(List.of(), world.refreshed);
		world.biomes.clear();
		script.area(world.world(), 0, -500, 0, 3, 500, 3).biome(swamp);
		assertEquals(384 / 4, world.biomes.size());
	}

	/** Since Minecraft 26.4. */
	@Test
	void everyBlockCanHaveItsOwn() throws Throwable {
		platform.biomeSize = 1;
		FakeWorld world = new FakeWorld("world");
		TestScript script = start(_ -> {});
		List<String> changed = new ArrayList<>();
		world.onBiome = changed::add;
		script.area(world.world(), 15, 59, -1, 16, 60, -1).biome(Biome.SWAMP);
		assertEquals(List.of("15 59 -1", "15 60 -1", "16 59 -1", "16 60 -1"), changed);
	}

	@Test
	void bigOnesTakeSeveralTicks() throws Throwable {
		FakeWorld world = new FakeWorld("world");
		TestScript script = start(_ -> {});
		world.onBiome = _ -> sleep(11);
		// Three chunks
		Area area = script.area(world.world(), 0, 0, 0, 47, 0, 0);
		area.biome(Biome.SWAMP);
		// This one waits for it, so that it counts in the end.
		area.biome(Biome.DESERT);
		assertEquals(List.of("0 0"), world.refreshed);
		platform.tick(1);
		assertEquals(List.of("0 0", "1 0"), world.refreshed);
		platform.tick(10);
		assertEquals(List.of("0 0", "1 0", "2 0", "0 0", "1 0", "2 0"), world.refreshed);
		assertSame(Biome.DESERT, world.biomeAt(0, 0, 0));
		assertSame(Biome.DESERT, world.biomeAt(47, 0, 0));
		assertEquals(0, platform.tasks.size());

		// When the script goes, nobody goes on with it.
		area.biome(Biome.SWAMP);
		runtime.close();
		platform.tick(10);
		assertSame(Biome.SWAMP, world.biomeAt(0, 0, 0));
		assertSame(Biome.DESERT, world.biomeAt(47, 0, 0));
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			throw new IllegalStateException(e);
		}
	}

	@Test
	void areasWaitUntilTheServerKnowsIt() throws Throwable {
		FakeWorld world = new FakeWorld("world");
		startWithMoon();
		TestScript script = start(runtime, _ -> {});
		Area area = script.area(world.world(), 0, 0, 0, 3, 3, 3);
		area.biome(moon);
		assertEquals(Map.of(), world.biomes);
		assertFalse(moon.is(world.at(1, 1, 1)));
		Biome known = FakeRegistries.biome("script.java:moon");
		platform.biomes.put(MOON, known);
		area.biome(moon);
		assertSame(known, world.biomeAt(0, 0, 0));
		assertTrue(moon.is(world.at(1, 1, 1)));
		assertFalse(moon.is(world.at(4, 1, 1)));
	}
}
