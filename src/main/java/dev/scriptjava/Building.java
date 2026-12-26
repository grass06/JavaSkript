package dev.scriptjava;

import org.bukkit.Material;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;
import org.bukkit.generator.LimitedRegion;
import org.bukkit.structure.Structure;
import org.bukkit.util.BlockVector;

/** Blocks that {@link Area#save} remembered, to put them into new parts of a world. */
final class Building {
	/** The server makes 16 by 16 blocks at a time, and things can only go on into the ones next to them. */
	private static final int MOST = 48;
	/** How far down there's something below it, where the ground is lower. */
	private static final int FOUNDATION = 12;

	private final Structure blocks;

	Building(String name, Structure blocks) {
		BlockVector size = blocks.getSize();
		if (Math.max(size.getBlockX(), size.getBlockZ()) > MOST) {
			throw new IllegalArgumentException("\"" + name + "\" is too big. It can be up to " + MOST + " blocks wide.");
		}
		this.blocks = blocks;
	}

	void place(Spot spot) {
		StructureRotation turn = StructureRotation.values()[spot.random().nextInt(StructureRotation.values().length)];
		BlockVector size = blocks.getSize();
		boolean isSideways = turn == StructureRotation.CLOCKWISE_90 || turn == StructureRotation.COUNTERCLOCKWISE_90;
		int sizeX = isSideways ? size.getBlockZ() : size.getBlockX();
		int sizeZ = isSideways ? size.getBlockX() : size.getBlockZ();
		LimitedRegion region = spot.region();
		int lowX = low(spot.x(), sizeX, region.getCenterBlockX());
		int lowZ = low(spot.z(), sizeZ, region.getCenterBlockZ());
		int lowY = spot.y() - 1;
		Material earth = spot.get(0, -2, 0);

		// It turns around the corner that's put somewhere, so that isn't always the lowest one.
		int cornerX = turn == StructureRotation.CLOCKWISE_90 || turn == StructureRotation.CLOCKWISE_180 ? lowX + sizeX - 1 : lowX;
		int cornerZ = turn == StructureRotation.CLOCKWISE_180 || turn == StructureRotation.COUNTERCLOCKWISE_90 ? lowZ + sizeZ - 1 : lowZ;
		blocks.place(region, new BlockVector(cornerX, lowY, cornerZ), false, turn, Mirror.NONE, 0, 1, spot.random());

		if (!earth.isSolid()) return;
		for (int x = lowX; x < lowX + sizeX; x++) {
			for (int z = lowZ; z < lowZ + sizeZ; z++) {
				if (!region.getType(x, lowY, z).isSolid()) continue;
				for (int y = lowY - 1; y > lowY - FOUNDATION && region.isInRegion(x, y, z) && !region.getType(x, y, z).isSolid(); y--) {
					region.setType(x, y, z, earth);
				}
			}
		}
	}

	/** With this, its middle is at the spot, or as close to it as it can be. */
	private static int low(int spot, int size, int chunk) {
		return Math.clamp(spot - size / 2, chunk - 16, chunk + 32 - size);
	}
}
