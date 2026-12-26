package dev.scriptjava;

import java.util.List;
import java.util.Objects;
import java.util.Random;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.BlockPopulator;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;

/** Makes a world out of its {@link Ground}. The server asks for 16 by 16 blocks at a time, from several threads at once. */
final class TerrainGenerator extends ChunkGenerator {
	/** How far from the middle of the world the spawn can be, to be on dry ground. */
	private static final int SPAWN_REACH = 3000;
	/** So many blocks above the bottom of the world, there are no tunnels. */
	private static final int SOLID = 4;

	/** One place seen from above, filled from the top to the bottom. Many of the same blocks at once are a lot faster than one by one. */
	private static final class Column {
		private final ChunkData chunk;
		private final int x;
		private final int z;
		private int top;
		/** Null for air. */
		private Material block;

		private Column(ChunkData chunk, int x, int z) {
			this.chunk = chunk;
			this.x = x;
			this.z = z;
		}

		private void goOnWith(Material next, int y) {
			if (next == block) return;
			if (block != null) chunk.setRegion(x, y + 1, z, x + 1, top + 1, z + 1, block);
			block = next;
			top = y;
		}
	}

	private volatile Ground ground;
	private volatile boolean wasAsked;

	TerrainGenerator(Ground ground) {
		this.ground = ground;
	}

	/** Goes on with the ground of another one. Places that are there already stay as they are. */
	void use(TerrainGenerator newer) {
		ground = newer.ground;
	}

	/** Whether the server really asks this for the ground of its new world. Makes the first part of it to find out. */
	boolean makes(World world) {
		world.getChunkAt(world.getSpawnLocation());
		return wasAsked;
	}

	@Override
	public boolean isParallelCapable() {
		return true;
	}

	@Override
	public void generateNoise(WorldInfo world, Random random, int chunkX, int chunkZ, ChunkData chunk) {
		wasAsked = true;
		Ground all = ground;
		for (int x = chunkX * 16; x < chunkX * 16 + 16; x++) {
			for (int z = chunkZ * 16; z < chunkZ * 16 + 16; z++) build(all, x, z, chunk);
		}
	}

	private static void build(Ground all, int x, int z, ChunkData chunk) {
		int lowest = chunk.getMinHeight();
		int highest = chunk.getMaxHeight() - 1;
		Ground.Place place = all.at(x, z);
		Ground part = place.part();
		int surface = place.surface(lowest, highest);
		int sea = part.sea == null ? lowest - 1 : Math.min(part.sea.height(), highest);
		boolean steep = all.isSteep(x, z, place);
		Column column = new Column(chunk, x & 15, z & 15);
		int depth = 0;
		for (int y = Math.max(surface, sea); y >= lowest; y--) {
			if (y <= surface && part.hasGround(x, y, z)) {
				Material block = y == lowest && !part.floats() ? Material.BEDROCK : part.block(x, y, z, depth, steep);
				column.goOnWith(y > lowest + SOLID && part.hasTunnel(x, y, z, surface) ? null : block, y);
				depth++;
			} else {
				column.goOnWith(y <= sea ? part.sea.liquid() : null, y);
				// Islands above each other all have grass on them. The bottom of a cave doesn't.
				depth = part.floats() ? 0 : surface - y + 1;
			}
		}
		column.goOnWith(null, lowest - 1);
	}

	/** The server means the first block that's free. */
	@Override
	public int getBaseHeight(WorldInfo world, Random random, int x, int z, HeightMap map) {
		int top = ground.top(x, z, world.getMinHeight(), world.getMaxHeight() - 1);
		Terrain.Sea sea = ground.partAt(x, z).sea;
		boolean isWithoutSea = map == HeightMap.OCEAN_FLOOR || map == HeightMap.OCEAN_FLOOR_WG;
		return (sea == null || isWithoutSea ? top : Math.max(top, sea.height())) + 1;
	}

	/** The dry place that's closest to the middle. */
	@Override
	public Location getFixedSpawnLocation(World world, Random random) {
		int lowest = world.getMinHeight();
		for (int distance = 0; distance < SPAWN_REACH; distance += 8) {
			for (int angle = 0; angle < 360; angle += 45) {
				int x = (int) Math.round(Math.cos(Math.toRadians(angle)) * distance);
				int z = (int) Math.round(Math.sin(Math.toRadians(angle)) * distance);
				int y = ground.top(x, z, lowest, world.getMaxHeight() - 1);
				Terrain.Sea sea = ground.partAt(x, z).sea;
				if (y >= lowest && (sea == null || y >= sea.height())) return new Location(world, x, y + 1, z);
			}
		}
		Terrain.Sea sea = ground.partAt(0, 0).sea;
		return new Location(world, 0, sea == null ? 65 : sea.height() + 1, 0);
	}

	@Override
	public BiomeProvider getDefaultBiomeProvider(WorldInfo world) {
		return new BiomeProvider() {
			@Override
			public Biome getBiome(WorldInfo world, int x, int y, int z) {
				return biome(ground.partAt(x, z));
			}

			@Override
			public List<Biome> getBiomes(WorldInfo world) {
				return ground.kinds().map(TerrainGenerator::biome).distinct().toList();
			}
		};
	}

	private static Biome biome(Ground part) {
		return Objects.requireNonNullElse(part.biome, Biome.PLAINS);
	}

	@Override
	public boolean shouldGenerateDecorations(WorldInfo world, Random random, int chunkX, int chunkZ) {
		return middle(chunkX, chunkZ).nature;
	}

	@Override
	public boolean shouldGenerateMobs(WorldInfo world, Random random, int chunkX, int chunkZ) {
		return middle(chunkX, chunkZ).nature;
	}

	@Override
	public boolean shouldGenerateStructures(WorldInfo world, Random random, int chunkX, int chunkZ) {
		return middle(chunkX, chunkZ).structures;
	}

	private Ground middle(int chunkX, int chunkZ) {
		return ground.partAt(chunkX * 16 + 8, chunkZ * 16 + 8);
	}

	@Override
	public List<BlockPopulator> getDefaultPopulators(World world) {
		return List.of(new Scatter(() -> ground));
	}
}
