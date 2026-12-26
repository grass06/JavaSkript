package dev.scriptjava;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.TreeType;
import org.bukkit.World;
import org.bukkit.block.Biome;

/**
 * The ground of a world of your own. Chain what it looks like, and make the world with it: {@code terrain().height((x, z) ->
 * 64 + 10 * noise(x, z, 100)).world("moon")}. The code in it runs for thousands of places and on other threads, so let it
 * only calculate things.
 */
public final class Terrain {
	/** How high the ground is at a place. */
	@FunctionalInterface
	public interface Height {
		/** @return the y of the highest block */
		double at(int x, int z) throws Exception;
	}

	/** Whether there's ground at a place. */
	@FunctionalInterface
	public interface Shape {
		boolean at(int x, int y, int z) throws Exception;
	}

	/** Which block is on top at a place. */
	@FunctionalInterface
	public interface Top {
		/** @return null for the usual one */
		Material at(int x, int y, int z) throws Exception;
	}

	record Sea(int height, Material liquid) {}

	/** @param size how many blocks are at each place */
	record Ore(Material block, double perChunk, int size) {}

	/** Something that's on the ground here and there. */
	record Thing(double perChunk, ThingCallback<Spot> code) {}

	final ScriptRuntime script;
	/** The ones next to each other in this list are next to each other in the world. None when it's all the same. */
	final List<Terrain> parts;

	/** All of these are null as long as nobody says them. */
	Height height;
	Shape shape;
	List<Material> layers;
	Top top;
	Material cliffs;
	Sea sea;
	Biome biome;
	/** Instead of the other one, when it's one of a script. */
	private ScriptBiome ownBiome;

	boolean nature;
	boolean caves;
	boolean structures;
	double size = 300;
	final List<Ore> ores = new ArrayList<>();
	final List<Thing> things = new ArrayList<>();

	Terrain(ScriptRuntime script, List<Terrain> parts) {
		this.script = script;
		this.parts = parts;
	}

	/** The y of the highest block, the same everywhere: {@code height(80)}. When you don't say it, that's 64. */
	public Terrain height(double y) {
		return height((_, _) -> y);
	}

	/** The y of the highest block at each place: {@code height((x, z) -> 64 + 10 * noise(x, z, 100))}. */
	public Terrain height(Height code) {
		height = code;
		return this;
	}

	/**
	 * Whether there's ground at each place: {@code shape((x, y, z) -> y > 60 && y < 120 && noise(x, y, z, 50) > 0.3)}. Alone,
	 * that's ground which floats. Together with a height it takes some of the ground away.
	 */
	public Terrain shape(Shape code) {
		shape = code;
		return this;
	}

	/**
	 * What the ground is made of, from the top to the bottom: {@code ground(Material.GRASS_BLOCK, Material.DIRT,
	 * Material.STONE)}. There's 1 block of the first one and 3 of the next ones, and the last one is all the rest.
	 */
	public Terrain ground(Material... layers) {
		if (layers.length == 0) throw new IllegalArgumentException("Which blocks? For example ground(Material.GRASS_BLOCK, Material.DIRT, Material.STONE).");
		this.layers = List.of(layers);
		return this;
	}

	/** Puts another block on top at some places: {@code top((x, y, z) -> y > 100 ? Material.SNOW_BLOCK : null)}. */
	public Terrain top(Top code) {
		top = code;
		return this;
	}

	/** What the ground looks like where it's very steep: {@code cliffs(Material.STONE)}. */
	public Terrain cliffs(Material block) {
		cliffs = block;
		return this;
	}

	/** Puts everything that's lower under water: {@code sea(62)}. That's the y of the highest water. */
	public Terrain sea(int y) {
		return sea(y, Material.WATER);
	}

	/** Like the other one, but it isn't water: {@code sea(40, Material.LAVA)}. */
	public Terrain sea(int y, Material liquid) {
		sea = new Sea(y, liquid);
		return this;
	}

	/** Decides about the colors, the weather and the mobs. When you don't say it, it's {@code Biome.PLAINS}. */
	public Terrain biome(Biome biome) {
		this.biome = biome;
		ownBiome = null;
		return this;
	}

	/** Like the other one, with a biome of your own: {@code biome(customBiome("moon").sky("#000000"))}. */
	public Terrain biome(ScriptBiome biome) {
		ownBiome = biome;
		return this;
	}

	/** Only when the world is made, so that a script can say everything about all of its biomes before one is missing. */
	private void findBiomes() {
		if (ownBiome != null) biome = ownBiome.biome();
		parts.forEach(Terrain::findBiomes);
	}

	/** Adds what the biome has in a normal world: trees, flowers, ores, animals. */
	public Terrain nature() {
		nature = true;
		return this;
	}

	/** Makes tunnels. */
	public Terrain caves() {
		caves = true;
		return this;
	}

	/** Adds the villages, temples and other buildings that the biome has in a normal world. */
	public Terrain structures() {
		structures = true;
		return this;
	}

	/** About how wide this is in blocks, as a part in {@code terrain(plains, mountains)}. When you don't say it, that's 300. */
	public Terrain size(double blocks) {
		if (!(blocks > 0)) throw new IllegalArgumentException("The size has to be more than 0.");
		size = blocks;
		return this;
	}

	/**
	 * Puts ore into the lowest layer of the ground: {@code ore(Material.IRON_ORE, 8, 6)}.
	 *
	 * @param perChunk at how many places in 16 by 16 blocks. 0.1 is one place in 10 times that
	 * @param size how many blocks are at each place
	 */
	public Terrain ore(Material block, double perChunk, int size) {
		if (size < 1) throw new IllegalArgumentException("The size has to be 1 or more.");
		ores.add(new Ore(block, checked(perChunk), size));
		return this;
	}

	/**
	 * Puts blocks on the ground here and there: {@code scatter(3, Material.CACTUS)}.
	 *
	 * @param perChunk how many in 16 by 16 blocks. 0.1 is one in 10 times that
	 */
	public Terrain scatter(double perChunk, Material block) {
		return scatter(perChunk, spot -> spot.set(0, 0, 0, block));
	}

	/** Lets trees grow here and there: {@code scatter(2, TreeType.CHERRY)}. */
	public Terrain scatter(double perChunk, TreeType tree) {
		return scatter(perChunk, spot -> spot.tree(tree));
	}

	/**
	 * Puts blocks on the ground that {@link Area#save} remembered: {@code scatter(0.02, "ruin")}. They're turned around
	 * randomly, and their lowest layer goes into the ground. They can be up to 48 blocks wide.
	 */
	public Terrain scatter(double perChunk, String name) {
		return scatter(perChunk, script.platform().building(name));
	}

	/** Runs code for places on the ground here and there: {@code scatter(1, spot -> spot.set(0, 2, 0, Material.GLOWSTONE))}. */
	public Terrain scatter(double perChunk, ThingCallback<Spot> code) {
		things.add(new Thing(checked(perChunk), code));
		return this;
	}

	private static double checked(double perChunk) {
		if (!(perChunk >= 0)) throw new IllegalArgumentException("There can't be less than 0 of something.");
		return perChunk;
	}

	/**
	 * Makes a world with this ground: {@code terrain().height(80).world("plots")}. When it's there already, it's loaded, and
	 * only places where nobody has been yet get this ground. While you try things, put {@code deleteWorld("plots")} in front.
	 */
	public World world(String name) {
		return world(name, World.Environment.NORMAL);
	}

	/** Like the other one, with the sky and the light of the nether or the end: {@code world("moon", World.Environment.THE_END)}. */
	public World world(String name, World.Environment like) {
		return Worlds.terrain(name, like, generator(), script::log);
	}

	TerrainGenerator generator() {
		findBiomes();
		return new TerrainGenerator(Ground.of(this));
	}
}
