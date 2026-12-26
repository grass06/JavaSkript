package dev.scriptjava;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.generator.BlockPopulator;
import org.bukkit.generator.LimitedRegion;
import org.bukkit.generator.WorldInfo;

/** Puts ore into new ground, and everything that {@link Terrain#scatter} says on it. */
final class Scatter extends BlockPopulator {
	private static final BlockFace[] SIDES = {BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN};
	/** Between islands, most places for ore are in the air. */
	private static final int TRIES = 30;

	private final Supplier<Ground> ground;

	Scatter(Supplier<Ground> ground) {
		this.ground = ground;
	}

	@Override
	public void populate(WorldInfo world, Random random, int chunkX, int chunkZ, LimitedRegion region) {
		Ground all = ground.get();
		List<Ground> kinds = all.kinds().toList();
		for (Ground kind : kinds) {
			for (Terrain.Ore ore : kind.ores) {
				for (int i = times(ore.perChunk(), random); i > 0; i--) place(ore, all, kind, random, region);
			}
		}
		for (Ground kind : kinds) {
			for (Terrain.Thing thing : kind.things) {
				for (int i = times(thing.perChunk(), random); i > 0; i--) place(thing, all, kind, random, region);
			}
		}
	}

	/** 2.5 is 2 in one half of the chunks and 3 in the other. */
	private static int times(double perChunk, Random random) {
		return (int) (perChunk + random.nextDouble());
	}

	private static int inChunk(int start, Random random) {
		return start + random.nextInt(16);
	}

	private static void place(Terrain.Ore ore, Ground all, Ground kind, Random random, LimitedRegion region) {
		int lowest = region.getWorld().getMinHeight() + 1;
		for (int i = 0; i < TRIES; i++) {
			int x = inChunk(region.getCenterBlockX(), random);
			int z = inChunk(region.getCenterBlockZ(), random);
			if (all.partAt(x, z) != kind) return;
			int top = all.top(x, z, lowest, region.getWorld().getMaxHeight() - 1);
			if (top < lowest) continue;
			int y = random.nextInt(lowest, top + 1);
			if (region.getType(x, y, z) != kind.deepest()) continue;
			grow(ore, kind.deepest(), x, y, z, random, region);
			return;
		}
	}

	/** Goes on next to a random block of the ore, until it's big enough or can't get out of a corner. */
	private static void grow(Terrain.Ore ore, Material into, int x, int y, int z, Random random, LimitedRegion region) {
		List<int[]> blocks = new ArrayList<>();
		blocks.add(new int[] {x, y, z});
		region.setType(x, y, z, ore.block());
		for (int i = 0; i < ore.size() * 4 && blocks.size() < ore.size(); i++) {
			int[] from = blocks.get(random.nextInt(blocks.size()));
			BlockFace side = SIDES[random.nextInt(SIDES.length)];
			int[] next = {from[0] + side.getModX(), from[1] + side.getModY(), from[2] + side.getModZ()};
			if (!region.isInRegion(next[0], next[1], next[2]) || region.getType(next[0], next[1], next[2]) != into) continue;
			region.setType(next[0], next[1], next[2], ore.block());
			blocks.add(next);
		}
	}

	private static void place(Terrain.Thing thing, Ground all, Ground kind, Random random, LimitedRegion region) {
		int x = inChunk(region.getCenterBlockX(), random);
		int z = inChunk(region.getCenterBlockZ(), random);
		if (all.partAt(x, z) != kind) return;
		int lowest = region.getWorld().getMinHeight();
		int y = all.top(x, z, lowest, region.getWorld().getMaxHeight() - 2);
		// Not over a tunnel, and not where there's something already. Grass doesn't matter.
		if (y < lowest || !region.getType(x, y, z).isSolid() || isTaken(region.getType(x, y + 1, z))) return;
		kind.place(thing, new Spot(region, random, x, y + 1, z));
	}

	private static boolean isTaken(Material block) {
		return block.isSolid() || block == Material.WATER || block == Material.LAVA;
	}
}
