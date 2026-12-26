package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.generator.ChunkGenerator.ChunkData;
import org.junit.jupiter.api.Test;

/** Ground for worlds, and what the server gets when it asks for a piece of it. */
class TerrainTest extends RunningScriptTest {
	private static final int LOWEST = -64;
	private static final int HIGHEST = 319;
	private final FakeWorld world = new FakeWorld("moon");
	private Terrain terrain;

	/** 16 by 16 blocks from the bottom of the world to the top. */
	private static Material[][][] chunk(TerrainGenerator generator, int chunkX, int chunkZ) {
		Material[][][] blocks = new Material[16][16][HIGHEST - LOWEST + 1];
		ChunkData data = FakeWorld.proxy(ChunkData.class, (_, method, args) -> switch (method.getName()) {
			case "getMinHeight" -> LOWEST;
			case "getMaxHeight" -> HIGHEST + 1;
			case "setRegion" -> {
				assertNotNull(args[6]);
				for (int x = (int) args[0]; x < (int) args[3]; x++) {
					for (int z = (int) args[2]; z < (int) args[5]; z++) {
						for (int y = (int) args[1]; y < (int) args[4]; y++) blocks[x][z][y - LOWEST] = (Material) args[6];
					}
				}
				yield null;
			}
			default -> throw new UnsupportedOperationException(method.toString());
		});
		generator.generateNoise(null, new Random(), chunkX, chunkZ, data);
		return blocks;
	}

	private static Material[] column(TerrainGenerator generator, int x, int z) {
		return chunk(generator, x >> 4, z >> 4)[x & 15][z & 15];
	}

	/** From the top, without the air above: "64 GRASS_BLOCK, 63 to 61 DIRT, 60 to -63 STONE, -64 BEDROCK". */
	private static String describe(Material[] column) {
		List<String> parts = new ArrayList<>();
		for (int y = HIGHEST; y >= LOWEST; ) {
			int from = y;
			Material type = column[y - LOWEST];
			while (y >= LOWEST && column[y - LOWEST] == type) y--;
			if (parts.isEmpty() && type == null) continue;
			parts.add(from + (from == y + 1 ? "" : " to " + (y + 1)) + " " + (type == null ? "nothing" : type));
		}
		return String.join(", ", parts);
	}

	private String columnAt(int x, int z) {
		return describe(column(terrain.generator(), x, z));
	}

	/** The y of the highest block. */
	private static int height(Material[] column) {
		int y = HIGHEST;
		while (y >= LOWEST && column[y - LOWEST] == null) y--;
		return y;
	}

	private void startWithTerrain() throws Throwable {
		start(script -> terrain = script.terrain());
	}

	@Test
	void itsFlatGrassWhenNothingIsSaid() throws Throwable {
		startWithTerrain();
		for (int place : List.of(0, 1000, -1)) {
			assertEquals("64 GRASS_BLOCK, 63 to 61 DIRT, 60 to -63 STONE, -64 BEDROCK", columnAt(place, -place));
		}
	}

	@Test
	void theCodeSaysHowHighItIs() throws Throwable {
		startWithTerrain();
		terrain.height((x, z) -> x + z / 100.0);
		TerrainGenerator generator = terrain.generator();
		assertEquals(7, height(column(generator, 7, 0)));
		assertEquals(20, height(column(generator, 20, 99)));
		assertEquals(21, height(column(generator, 20, 100)));
		assertEquals(-18, height(column(generator, -17, -1)));
		// The world has an end.
		assertEquals("319 GRASS_BLOCK, 318 to 316 DIRT, 315 to -63 STONE, -64 BEDROCK", describe(column(generator, 100_000, 0)));
		assertEquals("-64 BEDROCK", describe(column(generator, -100_000, 0)));
		terrain.height(-60);
		assertEquals("-60 GRASS_BLOCK, -61 to -63 DIRT, -64 BEDROCK", columnAt(5, 5));
	}

	@Test
	void itHasLayers() throws Throwable {
		startWithTerrain();
		terrain.height(0).ground(Material.END_STONE);
		assertEquals("0 to -63 END_STONE, -64 BEDROCK", columnAt(0, 0));
		terrain.ground(Material.SAND, Material.SANDSTONE);
		assertEquals("0 SAND, -1 to -63 SANDSTONE, -64 BEDROCK", columnAt(0, 0));
		terrain.ground(Material.SAND, Material.SAND, Material.SANDSTONE, Material.STONE);
		assertEquals("0 to -3 SAND, -4 to -6 SANDSTONE, -7 to -63 STONE, -64 BEDROCK", columnAt(0, 0));
		String message = assertThrows(IllegalArgumentException.class, () -> terrain.ground()).getMessage();
		assertEquals("Which blocks? For example ground(Material.GRASS_BLOCK, Material.DIRT, Material.STONE).", message);
	}

	@Test
	void whatIsLowIsUnderTheSea() throws Throwable {
		startWithTerrain();
		terrain.height((x, _) -> 58 + x).sea(62);
		// Grass doesn't grow under water.
		assertEquals("62 to 59 WATER, 58 to 55 DIRT, 54 to -63 STONE, -64 BEDROCK", columnAt(0, 0));
		assertEquals("62 WATER, 61 to 58 DIRT, 57 to -63 STONE, -64 BEDROCK", columnAt(3, 0));
		assertEquals("62 GRASS_BLOCK, 61 to 59 DIRT, 58 to -63 STONE, -64 BEDROCK", columnAt(4, 0));
		terrain.ground(Material.SAND, Material.STONE).sea(59, Material.LAVA);
		assertEquals("59 LAVA, 58 SAND, 57 to -63 STONE, -64 BEDROCK", columnAt(0, 0));
		assertEquals("59 SAND, 58 to -63 STONE, -64 BEDROCK", columnAt(1, 0));
	}

	@Test
	void codeCanChooseWhatsOnTop() throws Throwable {
		startWithTerrain();
		terrain.height((x, _) -> 60 + 10 * x).top((x, y, z) -> y >= 80 ? Material.SNOW_BLOCK : z == 3 ? Material.GRAVEL : null).sea(65);
		assertEquals("80 SNOW_BLOCK, 79 to 77 DIRT, 76 to -63 STONE, -64 BEDROCK", columnAt(2, 3));
		assertEquals("70 GRAVEL, 69 to 67 DIRT, 66 to -63 STONE, -64 BEDROCK", columnAt(1, 3));
		assertEquals("70 GRASS_BLOCK, 69 to 67 DIRT, 66 to -63 STONE, -64 BEDROCK", columnAt(1, 4));
		assertEquals("65 to 61 WATER, 60 GRAVEL, 59 to 57 DIRT, 56 to -63 STONE, -64 BEDROCK", columnAt(0, 3));
	}

	@Test
	void steepPlacesCanLookDifferent() throws Throwable {
		startWithTerrain();
		terrain.height((x, _) -> x < 5 ? 60 + x : 80).cliffs(Material.ANDESITE);
		assertEquals("63 GRASS_BLOCK, 62 to 60 DIRT, 59 to -63 STONE, -64 BEDROCK", columnAt(3, 0));
		assertEquals("64 GRASS_BLOCK, 63 to 61 DIRT, 60 to -63 STONE, -64 BEDROCK", columnAt(4, 0));
		assertEquals("80 to 77 ANDESITE, 76 to -63 STONE, -64 BEDROCK", columnAt(5, 0));
		assertEquals("80 GRASS_BLOCK, 79 to 77 DIRT, 76 to -63 STONE, -64 BEDROCK", columnAt(6, 0));
	}

	@Test
	void aShapeAloneFloats() throws Throwable {
		startWithTerrain();
		terrain.shape((x, y, _) -> x == 0 && (y > 100 && y <= 110 || y > 40 && y <= 42));
		assertEquals("110 GRASS_BLOCK, 109 to 107 DIRT, 106 to 101 STONE, 100 to 43 nothing, 42 GRASS_BLOCK, 41 DIRT, 40 to -64 nothing", columnAt(0, 0));
		assertEquals("", columnAt(1, 0));
		terrain.sea(41);
		assertEquals("110 GRASS_BLOCK, 109 to 107 DIRT, 106 to 101 STONE, 100 to 43 nothing, 42 GRASS_BLOCK, 41 DIRT, 40 to -64 WATER", columnAt(0, 0));
		assertEquals("41 to -64 WATER", columnAt(1, 0));
	}

	@Test
	void aShapeCanTakeSomethingAway() throws Throwable {
		startWithTerrain();
		terrain.height(70).shape((x, y, _) -> x == 1 ? y < 65 : y < 10 || y > 20);
		assertEquals("70 GRASS_BLOCK, 69 to 67 DIRT, 66 to 21 STONE, 20 to 10 nothing, 9 to -63 STONE, -64 BEDROCK", columnAt(0, 0));
		// What was deep down before still looks like that.
		assertEquals("64 to -63 STONE, -64 BEDROCK", columnAt(1, 0));
	}

	@Test
	void cavesStayAwayFromTheSeaAndTheBottom() throws Throwable {
		startWithTerrain();
		terrain.height((x, _) -> x < 0 ? 50 : 80).sea(62).caves();
		TerrainGenerator generator = terrain.generator();
		int holes = 0;
		int openings = 0;
		for (int chunkX = -6; chunkX < 6; chunkX++) {
			for (int chunkZ = 0; chunkZ < 6; chunkZ++) {
				for (Material[][] row : chunk(generator, chunkX, chunkZ)) {
					for (Material[] column : row) {
						int ground = chunkX < 0 ? 50 : 80;
						for (int y = LOWEST; y <= ground; y++) {
							if (column[y - LOWEST] != null) continue;
							holes++;
							assertTrue(y > LOWEST + 4, "at the bottom: " + y);
							assertTrue(chunkX >= 0 || y < 50 - 8, "under the sea: " + y);
							if (y == 80) openings++;
						}
					}
				}
			}
		}
		assertTrue(holes > 5_000, "only " + holes);
		assertTrue(openings > 10, "only " + openings);
	}

	@Test
	void severalKindsAreNextToEachOther() throws Throwable {
		Map<Material, Integer> found = new EnumMap<>(Material.class);
		start(script -> terrain = script.terrain(
				script.terrain().height(40).ground(Material.SAND, Material.STONE),
				script.terrain().height(60).ground(Material.GRAVEL).size(100),
				script.terrain().height(100)));
		Ground ground = Ground.of(terrain);
		for (int z = 0; z < 20; z++) {
			int before = 0;
			Material last = null;
			for (int x = 0; x < 200 * 16; x++) {
				Ground.Place place = ground.at(x, z * 500);
				int y = (int) Math.floor(place.height());
				Material top = place.part().block(x, 200, 0, 0, false);
				found.merge(top, 1, Integer::sum);
				if (last != null) {
					// The first and the last one are never neighbours, and there are no walls between them.
					assertFalse(last != top && last != Material.GRAVEL && top != Material.GRAVEL, last + " next to " + top);
					assertTrue(Math.abs(y - before) <= 4, "from " + before + " to " + y + " at " + x);
				}
				last = top;
				before = y;
			}
		}
		assertEquals(List.of(Material.GRASS_BLOCK, Material.GRAVEL, Material.SAND), found.keySet().stream().sorted((a, b) -> a.name().compareTo(b.name())).toList());
		int all = 20 * 200 * 16;
		assertEquals(3 / 7.0, found.get(Material.SAND) / (double) all, 0.12);
		assertEquals(1 / 7.0, found.get(Material.GRAVEL) / (double) all, 0.05);
		Material[][][] chunk = chunk(new TerrainGenerator(ground), 0, 0);
		assertEquals((int) Math.floor(ground.at(5, 9).height()), height(chunk[5][9]));
	}

	@Test
	void partsAreAsWideAsTheySay() throws Throwable {
		start(script -> terrain = script.terrain(script.terrain().size(200), script.terrain().size(50), script.terrain().size(200), script.terrain().size(200)));
		Ground ground = Ground.of(terrain);
		int changes = 0;
		int steps = 0;
		for (int z = 0; z < 50; z++) {
			Ground before = null;
			for (int x = 0; x < 20_000; x++, steps++) {
				Ground part = ground.partAt(x, z * 1000);
				if (part != before) changes++;
				before = part;
			}
		}
		assertEquals(162, steps / (double) changes, 40);
	}

	@Test
	void whatIsSaidAboutTheWholeCountsForItsParts() throws Throwable {
		start(script -> {
			Terrain plain = script.terrain().height(50);
			terrain = script.terrain(plain, script.terrain(plain, plain)).ground(Material.SAND, Material.STONE).sea(52);
			plain.height(20);
		});
		TerrainGenerator generator = terrain.generator();
		// The parts are what they were when the world was made.
		terrain.sea(100);
		for (int x = 0; x < 3000; x += 100) {
			assertEquals("52 to 21 WATER, 20 SAND, 19 to -63 STONE, -64 BEDROCK", describe(column(generator, x, 0)));
		}
	}

	@Test
	void mistakesInTheCodeShowOnce() throws Throwable {
		startWithTerrain();
		terrain.height((x, _) -> 10 / x);
		TerrainGenerator generator = terrain.generator();
		assertEquals(64, height(column(generator, 0, 0)));
		assertEquals(10, height(column(generator, 1, 0)));
		assertEquals(List.of("Error in Test.java (terrain): ArithmeticException: / by zero"), platform.logged());

		terrain.height((x, _) -> Math.sqrt(x));
		column(terrain.generator(), -20, 40);
		assertTrue(platform.logged().getLast().endsWith("IllegalArgumentException: The height at x -32 and z 32 isn't a number."), platform.logged().getLast());
		terrain.height(3).top((_, _, _) -> null).shape((_, y, _) -> y < 5 / 0);
		assertEquals("3 GRASS_BLOCK, 2 to 0 DIRT, -1 to -63 STONE, -64 BEDROCK", columnAt(0, 0));
	}

	/** The world stays until the server restarts, and players can still walk around in it. */
	@Test
	void itGoesOnWithoutTheScript() throws Throwable {
		startWithTerrain();
		TerrainGenerator generator = terrain.height((x, _) -> x).generator();
		runtime.close();
		assertEquals(9, height(column(generator, 9, 0)));
	}

	@Test
	void aLoadedWorldCanGetNewGround() throws Throwable {
		startWithTerrain();
		TerrainGenerator generator = terrain.height(10).generator();
		generator.use(terrain.height(20).generator());
		assertEquals(20, height(column(generator, 9, 0)));
	}

	@Test
	void theSpawnIsOnDryGround() throws Throwable {
		startWithTerrain();
		TerrainGenerator generator = terrain.height((x, z) -> x > 40 && z > 20 ? 70 : 50).sea(62).generator();
		Location spawn = generator.getFixedSpawnLocation(world.world(), new Random());
		assertEquals(71, spawn.getY());
		assertTrue(spawn.getX() > 40 && spawn.getX() < 80 && spawn.getZ() > 20 && spawn.getZ() < 60, spawn.toString());
		// Nothing but sea, and nothing at all
		assertEquals(world.at(0, 63, 0), terrain.height(50).generator().getFixedSpawnLocation(world.world(), new Random()));
		assertEquals(world.at(0, 65, 0), emptyShape().generator().getFixedSpawnLocation(world.world(), new Random()));
		assertEquals(world.at(0, 65, 0), terrain.height(64).sea(10).generator().getFixedSpawnLocation(world.world(), new Random()));
	}

	private Terrain emptyShape() throws Throwable {
		return new Terrain(runtime, List.of()).shape((_, _, _) -> false);
	}

	/** Villages ask for that before there's ground. */
	@Test
	void theServerCanAskHowHighItIs() throws Throwable {
		startWithTerrain();
		TerrainGenerator generator = terrain.height((x, _) -> 50 + x).sea(62).generator();
		assertEquals(56, generator.getBaseHeight(world.world(), new Random(), 5, 0, HeightMap.OCEAN_FLOOR_WG));
		assertEquals(63, generator.getBaseHeight(world.world(), new Random(), 5, 0, HeightMap.WORLD_SURFACE_WG));
		assertEquals(81, generator.getBaseHeight(world.world(), new Random(), 30, 0, HeightMap.OCEAN_FLOOR_WG));
		assertEquals(81, generator.getBaseHeight(world.world(), new Random(), 30, 0, HeightMap.WORLD_SURFACE_WG));
	}

	@Test
	void wrongNumbersAreMistakes() throws Throwable {
		startWithTerrain();
		assertThrows(IllegalArgumentException.class, () -> terrain.size(0));
		assertThrows(IllegalArgumentException.class, () -> terrain.ore(Material.IRON_ORE, 5, 0));
		assertThrows(IllegalArgumentException.class, () -> terrain.scatter(-1, Material.CACTUS));
		String message = assertThrows(IllegalArgumentException.class, () -> start(runtime(null), script -> script.terrain(new Terrain[0]))).getMessage();
		assertEquals("Which parts? For example terrain(plains, mountains).", message);
	}
}
