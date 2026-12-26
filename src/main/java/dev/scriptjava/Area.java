package dev.scriptjava;

import java.util.AbstractList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.RandomAccess;
import java.util.Set;
import java.util.function.DoubleConsumer;
import java.util.stream.IntStream;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;

/**
 * A box of blocks: {@code area(corner, otherCorner)}. The blocks at the corners are in it too. It knows who's in there, and
 * can run code when someone goes in or out.
 */
public final class Area {
	/** How often {@link #randomSpot} looks somewhere else before it gives up. */
	private static final int TRIES = 100;
	private static final Set<Material> UNSAFE = EnumSet.of(Material.FIRE, Material.SOUL_FIRE, Material.CAMPFIRE, Material.SOUL_CAMPFIRE,
			Material.MAGMA_BLOCK, Material.CACTUS, Material.SWEET_BERRY_BUSH, Material.WITHER_ROSE, Material.POINTED_DRIPSTONE,
			Material.POWDER_SNOW, Material.COBWEB, Material.NETHER_PORTAL, Material.END_PORTAL);
	private static final Particle.DustOptions EDGE = new Particle.DustOptions(Color.fromRGB(0x4DCDA4), 1.5f);
	/** How many ticks there are between two times that an edge is drawn, before its dust is gone. */
	private static final int EDGE_TICKS = 10;
	/** Farther away, nobody would see it. */
	private static final int EDGE_REACH = 64;
	/** How far a world goes on in each direction. */
	private static final int WORLD_REACH = 30_000_000;

	private final ScriptRuntime script;
	final World world;
	private final int lowX;
	private final int lowZ;
	private final int highX;
	private final int highZ;
	private int lowY;
	private int highY;
	/** Then it doesn't matter where in the world something is, also when that's below the lowest block. */
	private boolean isWhole;

	private PlayerCallback enter;
	private PlayerCallback leave;
	private final Set<Player> inside = new HashSet<>();
	/** Who has this can change blocks. Null when everyone can. */
	private String permission;
	/** Who has this can go in. Null when everyone can. */
	private String entryPermission;
	/** What others see then. */
	private String refusal;

	Area(ScriptRuntime script, World world, int x, int y, int z, int otherX, int otherY, int otherZ) {
		if (world == null) throw new IllegalArgumentException("This world isn't there. Is its name right?");
		this.script = script;
		this.world = world;
		lowX = Math.min(x, otherX);
		lowY = Math.min(y, otherY);
		lowZ = Math.min(z, otherZ);
		highX = Math.max(x, otherX);
		highY = Math.max(y, otherY);
		highZ = Math.max(z, otherZ);
	}

	static Area whole(ScriptRuntime script, World world) {
		Area area = new Area(script, world, -WORLD_REACH, 0, -WORLD_REACH, WORLD_REACH, 0, WORLD_REACH).fullHeight();
		area.isWhole = true;
		return area;
	}

	static Area around(ScriptRuntime script, Location middle, int blocks) {
		if (middle == null) throw new IllegalArgumentException("The middle isn't there (null).");
		return between(script, middle.clone().subtract(blocks, blocks, blocks), middle.clone().add(blocks, blocks, blocks));
	}

	static Area between(ScriptRuntime script, Location corner, Location other) {
		if (corner == null || other == null) throw new IllegalArgumentException("One of the corners isn't there (null).");
		if (!Objects.equals(corner.getWorld(), other.getWorld())) throw new IllegalArgumentException("The corners are in different worlds.");
		return new Area(script, corner.getWorld(), corner.getBlockX(), corner.getBlockY(), corner.getBlockZ(),
				other.getBlockX(), other.getBlockY(), other.getBlockZ());
	}

	/** Makes it go from the bottom of the world to the top, so that it doesn't matter how high the corners are. */
	public Area fullHeight() {
		lowY = world.getMinHeight();
		highY = world.getMaxHeight() - 1;
		return this;
	}

	/** Runs when a player goes in, also with a teleport. Whoever is in there when the script loads counts too. */
	public Area onEnter(PlayerCallback code) {
		enter = code;
		script.areas().watch(this);
		return this;
	}

	/** Runs when a player goes out, or leaves the server in there. */
	public Area onLeave(PlayerCallback code) {
		leave = code;
		script.areas().watch(this);
		return this;
	}

	/**
	 * Only lets players with this permission change something in it: {@code protect("my.build")}. Operators have all
	 * permissions. Explosions, fire and mobs can't break it either. Doors, buttons and chests still work.
	 */
	public Area protect(String permission) {
		this.permission = permission;
		script.areas().guard(this);
		return this;
	}

	/**
	 * Keeps players in there safe: they don't get hurt or hungry, and can't hurt other players. Monsters leave them alone
	 * and don't appear in there.
	 */
	public Area peaceful() {
		script.areas().calm(this);
		return this;
	}

	/**
	 * Only lets players with this permission go in: {@code onlyFor("my.vip", "<gold>This is for VIPs.")}. Others are sent
	 * back, and see the text above their hotbar. Operators have all permissions.
	 */
	public Area onlyFor(String permission, String text) {
		entryPermission = permission;
		refusal = text;
		script.areas().restrict(this);
		return this;
	}

	/** Forgets it: its code doesn't run any more, and everyone can build there again. */
	public void remove() {
		script.areas().forget(this);
		inside.clear();
	}

	public boolean contains(Location place) {
		return place.getWorld() != null && contains(place.getWorld(), place.getX(), place.getY(), place.getZ());
	}

	/** Whether a player or a mob stands in it. */
	public boolean contains(Entity entity) {
		return contains(entity.getWorld(), entity.getX(), entity.getY(), entity.getZ());
	}

	public boolean contains(Block block) {
		return contains(block.getWorld(), block.getX(), block.getY(), block.getZ());
	}

	private boolean contains(World where, double x, double y, double z) {
		if (isWhole) return where.equals(world);
		return x >= lowX && x < highX + 1 && z >= lowZ && z < highZ + 1 && y >= lowY && y < highY + 1 && where.equals(world);
	}

	/** Everyone who's in there now. */
	public List<Player> players() {
		return world.getPlayers().stream().filter(this::contains).toList();
	}

	/** Everything that's in there and isn't a block: mobs, items on the ground, and also players. */
	public List<Entity> entities() {
		if (isWhole) return world.getEntities();
		return world.getNearbyEntities(new BoundingBox(lowX, lowY, lowZ, highX + 1, highY + 1, highZ + 1)).stream()
				.filter(this::contains).toList();
	}

	/** Every block in it, also air, from the bottom to the top: {@code for (Block block : arena.blocks()) ...}. */
	public List<Block> blocks() {
		checkSize();
		return new Blocks();
	}

	private void checkSize() {
		if (isWhole) throw new IllegalStateException("A whole world is too big for that. Take an area in it: area(corner, otherCorner).");
	}

	/** Makes all of it this kind of block. {@code Material.AIR} makes it empty. */
	public void fill(Material type) {
		for (Block block : blocks()) block.setType(type);
	}

	/**
	 * Makes it another biome, with other colors, weather and mobs: {@code swamp.fullHeight().biome(Biome.SWAMP)}. The blocks
	 * stay the same. When it's big, this goes on for some seconds, so that the server doesn't have to wait.
	 *
	 * <p>Before Minecraft 26.4, biomes are made of boxes of 4 by 4 by 4 blocks, so it goes a bit over the edge.
	 */
	public void biome(Biome biome) {
		checkSize();
		int firstX = lowX >> 4;
		int firstZ = lowZ >> 4;
		int sizeX = (highX >> 4) - firstX + 1;
		int sizeZ = (highZ >> 4) - firstZ + 1;
		script.areas().biomes.add(IntStream.range(0, Math.multiplyExact(sizeX, sizeZ))
				.<Runnable>mapToObj(i -> () -> setBiome(firstX + i % sizeX, firstZ + i / sizeX, biome)).iterator());
	}

	private void setBiome(int chunkX, int chunkZ, Biome biome) {
		// It can be gone by now.
		if (!world.equals(script.platform().world(world.getName()))) return;
		// When it isn't loaded, the world only says which biome it would have.
		world.getChunkAt(chunkX, chunkZ);
		int size = script.platform().biomeSize();
		int top = Math.min(highY, world.getMaxHeight() - 1);
		boolean isNew = false;
		for (int x = Math.max(chunkX * 16, lowX & -size); x <= Math.min(highX, chunkX * 16 + 15); x += size) {
			for (int z = Math.max(chunkZ * 16, lowZ & -size); z <= Math.min(highZ, chunkZ * 16 + 15); z += size) {
				for (int y = Math.max(lowY, world.getMinHeight()) & -size; y <= top; y += size) {
					if (world.getBiome(x, y, z).equals(biome)) continue;
					world.setBiome(x, y, z, biome);
					isNew = true;
				}
			}
		}
		if (isNew) world.refreshChunk(chunkX, chunkZ);
	}

	/** Like the other one, with a biome of your own. While the server doesn't know that one yet, nothing changes. */
	public void biome(ScriptBiome biome) {
		if (biome.isReady()) biome(biome.biome());
	}

	/** Shows its edges to a player for this many ticks, with particles: {@code plot.outline(player, seconds(10))}. */
	public void outline(Player player, long ticks) {
		int times = (int) Math.clamp(Math.ceilDiv(ticks, EDGE_TICKS), 0, Integer.MAX_VALUE);
		script.repeat(times, EDGE_TICKS, (_, timer) -> {
			if (player.isOnline()) drawOutline(player);
			else timer.cancel();
		});
	}

	void drawOutline(Player player) {
		if (!player.getWorld().equals(world)) return;
		int[] x = {lowX, highX + 1};
		int[] y = {lowY, highY + 1};
		int[] z = {lowZ, highZ + 1};
		// There are four edges in each direction.
		for (int i = 0; i < 2; i++) {
			for (int j = 0; j < 2; j++) {
				int a = i;
				int b = j;
				if (isNear(player.getY(), y[a]) && isNear(player.getZ(), z[b])) drawEdge(player.getX(), x, at -> dust(player, at, y[a], z[b]));
				if (isNear(player.getX(), x[a]) && isNear(player.getZ(), z[b])) drawEdge(player.getY(), y, at -> dust(player, x[a], at, z[b]));
				if (isNear(player.getX(), x[a]) && isNear(player.getY(), y[b])) drawEdge(player.getZ(), z, at -> dust(player, x[a], y[b], at));
			}
		}
	}

	private static boolean isNear(double player, double place) {
		return Math.abs(player - place) <= EDGE_REACH;
	}

	/** @param player where the player is in this direction */
	private static void drawEdge(double player, int[] ends, DoubleConsumer dust) {
		double start = Math.max(ends[0], Math.floor(player) - EDGE_REACH);
		double end = Math.min(ends[1], Math.floor(player) + EDGE_REACH);
		double pause = end - start > 32 ? 1 : 0.5;
		for (double at = start; at <= end; at += pause) dust.accept(at);
	}

	private static void dust(Player player, double x, double y, double z) {
		player.spawnParticle(Particle.DUST, x, y, z, 1, 0, 0, 0, 0, EDGE, true);
	}

	/** The middle of it. */
	public Location center() {
		return new Location(world, (lowX + highX + 1) / 2.0, (lowY + highY + 1) / 2.0, (lowZ + highZ + 1) / 2.0);
	}

	/** A random place in it where a player can stand, for example to start a game. Null when there's no room. */
	public Location randomSpot() {
		checkSize();
		int height = highY - lowY + 1;
		for (int i = 0; i < TRIES; i++) {
			int x = Script.random(lowX, highX);
			int z = Script.random(lowZ, highZ);
			int start = Script.random(0, height - 1);
			// Down, so that a place in the air becomes the ground below it.
			for (int down = 0; down < height; down++) {
				int y = lowY + Math.floorMod(start - down, height);
				if (hasRoom(world.getBlockAt(x, y, z))) return new Location(world, x + 0.5, y, z + 0.5);
			}
		}
		return null;
	}

	private static boolean hasRoom(Block feet) {
		Block ground = feet.getRelative(BlockFace.DOWN);
		return isFree(feet) && ground.isSolid() && !UNSAFE.contains(ground.getType()) && isFree(feet.getRelative(BlockFace.UP));
	}

	private static boolean isFree(Block block) {
		return block.isPassable() && !block.isLiquid() && !UNSAFE.contains(block.getType());
	}

	/**
	 * Remembers all blocks in it, and what's in the chests, as a file with this name. {@link #restore} puts them back, also
	 * after a restart.
	 */
	public void save(String name) {
		checkSize();
		script.platform().saveBlocks(name, lowCorner(), highX - lowX + 1, highY - lowY + 1, highZ - lowZ + 1);
	}

	/** Puts the blocks back that {@link #save} remembered, for example after a game. */
	public void restore(String name) {
		script.platform().restoreBlocks(name, lowCorner());
	}

	private Location lowCorner() {
		return new Location(world, lowX, lowY, lowZ);
	}

	/** Whether it's a place where this player can't be. */
	boolean refuses(Player player, Location place) {
		return entryPermission != null && contains(place) && !player.hasPermission(entryPermission);
	}

	String refusal() {
		return refusal;
	}

	/** Whether this player can change blocks. */
	boolean lets(Player player) {
		return permission == null || player != null && player.hasPermission(permission);
	}

	/** @param player may have moved, or logged out */
	void lookWhoLeft(Player player) {
		if (inside.contains(player) && !contains(player)) left(player);
	}

	void left(Player player) {
		if (inside.remove(player) && leave != null) script.run("area", () -> leave.run(player));
	}

	void lookWhoEntered(Player player) {
		if (contains(player) && inside.add(player) && enter != null) script.run("area", () -> enter.run(player));
	}

	/** Like "31 x 41 x 31". */
	String size() {
		return (highX - lowX + 1) + " x " + (highY - lowY + 1) + " x " + (highZ - lowZ + 1);
	}

	/** What a script has to write to get it. */
	String code() {
		return "area(" + CopyCommand.world(world.getName()) + ", " + lowX + ", " + lowY + ", " + lowZ + ", " + highX + ", " + highY + ", " + highZ + ")";
	}

	/** Like "0 60 0 to 30 100 30 in world". */
	@Override
	public String toString() {
		if (isWhole) return "all of " + world.getName();
		return lowX + " " + lowY + " " + lowZ + " to " + highX + " " + highY + " " + highZ + " in " + world.getName();
	}

	/** Only makes a block when someone asks for it, because there can be millions. */
	private final class Blocks extends AbstractList<Block> implements RandomAccess {
		private final int sizeX = highX - lowX + 1;
		private final int sizeZ = highZ - lowZ + 1;
		private final int size = Math.toIntExact((long) sizeX * sizeZ * (highY - lowY + 1));

		@Override
		public Block get(int i) {
			Objects.checkIndex(i, size);
			return world.getBlockAt(lowX + i % sizeX, lowY + i / sizeX / sizeZ, lowZ + i / sizeX % sizeZ);
		}

		@Override
		public int size() {
			return size;
		}
	}
}
