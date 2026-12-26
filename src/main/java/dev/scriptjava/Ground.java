package dev.scriptjava;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.bukkit.Material;
import org.bukkit.block.Biome;

/** What a {@link Terrain} says, ready for the threads that make worlds. Nothing in here changes. */
final class Ground {
	/**
	 * One place, seen from above.
	 *
	 * @param height the y of the highest block, or NaN when only the shape says where there's ground
	 */
	record Place(Ground part, double height) {
		/** The highest block that can be ground, in a world that goes from the lowest to the highest y. */
		int surface(int lowest, int highest) {
			return part.floats() ? highest : (int) Math.clamp(Math.floor(height), lowest, highest);
		}
	}

	/** What it's like when nobody says anything. */
	private static final Ground USUAL = new Ground();
	private static final double USUAL_HEIGHT = 64;
	/** How thick the layers between the first and the last one are. */
	private static final int LAYER = 3;
	/** When the ground goes down this much from one block to the next, it's steep. */
	private static final int STEEP = 3;
	/** This much of a part is in between it and the next one, on both sides. */
	private static final double EDGE = 0.25;
	/** Measured: with this, parts are as wide as they should be. */
	private static final double WIDER = 1.43;

	private final ScriptRuntime script;
	private final Terrain.Height height;
	private final Terrain.Shape shape;
	private final List<Material> layers;
	private final Terrain.Top top;
	private final Material cliffs;
	final Terrain.Sea sea;
	/** Null for the usual one. */
	final Biome biome;
	final boolean nature;
	final boolean structures;
	private final boolean caves;
	final List<Terrain.Ore> ores;
	final List<Terrain.Thing> things;

	private final List<Ground> parts = new ArrayList<>();
	/** Where each part ends, from 0 to 1. */
	private final double[] ends;
	/** How wide the hills are that decide which part is where. */
	private final double wide;
	/** Otherwise the parts of a part would be at the same places as itself. */
	private final int shift;

	private Ground() {
		script = null;
		height = null;
		shape = null;
		layers = List.of(Material.GRASS_BLOCK, Material.DIRT, Material.STONE);
		top = null;
		cliffs = null;
		sea = null;
		biome = null;
		nature = false;
		structures = false;
		caves = false;
		ores = List.of();
		things = List.of();
		ends = new double[0];
		wide = 0;
		shift = 0;
	}

	/** @param whole has what the terrain itself doesn't say */
	private Ground(Terrain said, Ground whole, int shift) {
		script = said.script;
		boolean hasForm = said.height != null || said.shape != null;
		height = hasForm ? said.height : whole.height;
		shape = hasForm ? said.shape : whole.shape;
		layers = or(said.layers, whole.layers);
		top = or(said.top, whole.top);
		cliffs = or(said.cliffs, whole.cliffs);
		sea = or(said.sea, whole.sea);
		biome = or(said.biome, whole.biome);
		nature = said.nature || whole.nature;
		structures = said.structures || whole.structures;
		caves = said.caves || whole.caves;
		ores = Stream.of(whole.ores, said.ores).flatMap(List::stream).toList();
		things = Stream.of(whole.things, said.things).flatMap(List::stream).toList();

		this.shift = shift;
		ends = new double[said.parts.size()];
		double all = said.parts.stream().mapToDouble(part -> part.size).sum();
		wide = WIDER * all / ends.length * (ends.length - 1);
		double end = 0;
		for (Terrain part : said.parts) {
			end += part.size / all;
			ends[parts.size()] = end;
			parts.add(new Ground(part, this, shift + (parts.size() + 1) * 50_000));
		}
	}

	private static <T> T or(T own, T usual) {
		return own != null ? own : usual;
	}

	static Ground of(Terrain terrain) {
		return new Ground(terrain, USUAL, 0);
	}

	/** Every kind of ground in it. */
	Stream<Ground> kinds() {
		return parts.isEmpty() ? Stream.of(this) : parts.stream().flatMap(Ground::kinds);
	}

	/** Which kind of ground is there. */
	Ground partAt(int x, int z) {
		return parts.isEmpty() ? this : parts.get(index(share(x, z))).partAt(x, z);
	}

	Place at(int x, int z) {
		if (parts.isEmpty()) return new Place(this, heightAt(x, z));
		double share = share(x, z);
		int index = index(share);
		Place here = parts.get(index).at(x, z);
		double start = index == 0 ? 0 : ends[index - 1];
		double inside = (share - start) / (ends[index] - start);
		int next = inside < EDGE ? index - 1 : inside > 1 - EDGE ? index + 1 : index;
		if (next == index || next < 0 || next == parts.size()) return here;
		double other = parts.get(next).at(x, z).height;
		if (Double.isNaN(other) || Double.isNaN(here.height)) return here;
		// Half of each at the border
		double amount = 0.5 * (1 - Math.min(inside, 1 - inside) / EDGE);
		return new Place(here.part, here.height + (other - here.height) * amount);
	}

	private double share(int x, int z) {
		return parts.size() == 1 ? 0 : Noise.share(x + shift, z - shift, wide);
	}

	private int index(double share) {
		int index = 0;
		while (index < ends.length - 1 && share >= ends[index]) index++;
		return index;
	}

	private double heightAt(int x, int z) {
		if (height == null) return shape == null ? USUAL_HEIGHT : Double.NaN;
		try {
			double y = height.at(x, z);
			if (Double.isNaN(y)) throw new IllegalArgumentException("The height at x " + x + " and z " + z + " isn't a number.");
			return y;
		} catch (Throwable error) {
			script.report("terrain", error);
			return USUAL_HEIGHT;
		}
	}

	/** Whether only the shape says where there's ground. */
	boolean floats() {
		return height == null && shape != null;
	}

	/** Whether the shape has ground there. */
	boolean hasGround(int x, int y, int z) {
		if (shape == null) return true;
		try {
			return shape.at(x, y, z);
		} catch (Throwable error) {
			script.report("terrain", error);
			return true;
		}
	}

	/**
	 * Whether there's a tunnel. They stay away from the sea, or the water would hang in the air.
	 *
	 * @param surface the y of the highest block of the ground there
	 */
	boolean hasTunnel(int x, int y, int z, int surface) {
		if (!caves) return false;
		boolean isDry = sea == null || (floats() ? y : surface) > sea.height() + 4 || !floats() && y < surface - 8;
		return isDry && Noise.isTunnel(x, y, z);
	}

	/**
	 * What's there, if it isn't a tunnel.
	 *
	 * @param depth how many blocks of the ground are above it
	 * @param steep only when there are cliffs
	 */
	Material block(int x, int y, int z, int depth, boolean steep) {
		if (steep && depth <= LAYER * Math.max(1, layers.size() - 2)) return cliffs;
		if (depth > 0) return layers.get(Math.min((depth - 1) / LAYER + 1, layers.size() - 1));
		Material block = or(topAt(x, y, z), layers.getFirst());
		return sea == null || y >= sea.height() ? block : withoutGrass(block);
	}

	private Material topAt(int x, int y, int z) {
		if (top == null) return null;
		try {
			return top.at(x, y, z);
		} catch (Throwable error) {
			script.report("terrain", error);
			return null;
		}
	}

	/** These die under water. */
	private static Material withoutGrass(Material block) {
		return switch (block) {
			case GRASS_BLOCK, MYCELIUM -> Material.DIRT;
			case CRIMSON_NYLIUM, WARPED_NYLIUM -> Material.NETHERRACK;
			default -> block;
		};
	}

	void place(Terrain.Thing thing, Spot spot) {
		try {
			thing.code().run(spot);
		} catch (Throwable error) {
			script.report("terrain", error);
		}
	}

	/** The one that ore is in. */
	Material deepest() {
		return layers.getLast();
	}

	/** Whether this place has the blocks for cliffs. */
	boolean isSteep(int x, int z, Place here) {
		if (here.part.cliffs == null) return false;
		double low = here.height - STEEP;
		return at(x + 1, z).height <= low || at(x - 1, z).height <= low || at(x, z + 1).height <= low || at(x, z - 1).height <= low;
	}

	/** The y of the highest block of the ground, or less than the lowest when there's none. */
	int top(int x, int z, int lowest, int highest) {
		Place place = at(x, z);
		int y = place.surface(lowest, highest);
		while (y >= lowest && !place.part.hasGround(x, y, z)) y--;
		return y;
	}
}
