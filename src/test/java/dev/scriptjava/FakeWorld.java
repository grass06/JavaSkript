package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;

/** A world that's all air at first. Two with the same name are the same world. */
final class FakeWorld implements InvocationHandler {
	private record Place(int x, int y, int z) {}

	final Map<Object, Material> blocks = new HashMap<>();
	final List<Entity> entities = new ArrayList<>();
	/** What all blocks have, like "[facing=east]". */
	String blockStates = "";
	private final FakeData data = new FakeData();
	private final Map<Place, FakeData> chunks = new HashMap<>();
	/** By the box of 4 by 4 by 4 blocks. All others are plains. */
	final Map<Object, Biome> biomes = new HashMap<>();
	/** Gets every place where the biome is set, like "0 64 0". */
	Consumer<String> onBiome = _ -> {};
	/** The chunks that were sent to players again, like "0 -1". */
	final List<String> refreshed = new ArrayList<>();
	/** How many of which one, where, and what else it needs. */
	final List<String> particles = new ArrayList<>();
	/** Which one, how loud and how high, and where. */
	final List<String> sounds = new ArrayList<>();
	private final String name;
	private final World world = proxy(World.class, this);
	Location spawn = at(0.5, 64, 0.5);

	FakeWorld(String name) {
		this.name = name;
	}

	World world() {
		return world;
	}

	Biome biomeAt(int x, int y, int z) {
		return biomes.getOrDefault(new Place(x >> 2, y >> 2, z >> 2), Biome.PLAINS);
	}

	Location at(double x, double y, double z) {
		return new Location(world, x, y, z);
	}

	Block block(int x, int y, int z) {
		Place place = new Place(x, y, z);
		return proxy(Block.class, (proxy, method, args) -> switch (method.getName()) {
			case "getX" -> x;
			case "getY" -> y;
			case "getZ" -> z;
			case "getWorld" -> world;
			case "getLocation" -> at(x, y, z);
			case "getChunk" -> chunk(x >> 4, z >> 4);
			case "getType" -> blocks.getOrDefault(place, Material.AIR);
			case "setType" -> blocks.put(place, (Material) args[0]) == null ? null : null;
			case "getBlockData" -> proxy(BlockData.class, (_, _, _) -> "minecraft:"
					+ blocks.getOrDefault(place, Material.AIR).name().toLowerCase(Locale.ROOT) + blockStates);
			case "isSolid" -> blocks.getOrDefault(place, Material.AIR) != Material.AIR && !isLiquid(place);
			case "isPassable" -> blocks.getOrDefault(place, Material.AIR) == Material.AIR || isLiquid(place);
			case "isLiquid" -> isLiquid(place);
			case "getRelative" -> {
				BlockFace face = (BlockFace) args[0];
				yield block(x + face.getModX(), y + face.getModY(), z + face.getModZ());
			}
			case "equals" -> args[0] instanceof Block other && other.getX() == x && other.getY() == y && other.getZ() == z;
			case "hashCode" -> place.hashCode();
			case "toString" -> x + " " + y + " " + z;
			default -> throw new UnsupportedOperationException(method.toString());
		});
	}

	private Chunk chunk(int x, int z) {
		FakeData data = chunks.computeIfAbsent(new Place(x, 0, z), _ -> new FakeData());
		return proxy(Chunk.class, (_, method, _) -> switch (method.getName()) {
			case "getPersistentDataContainer" -> data.container();
			default -> throw new UnsupportedOperationException(method.toString());
		});
	}

	private boolean isLiquid(Place place) {
		return blocks.get(place) == Material.WATER;
	}

	@Override
	public Object invoke(Object proxy, Method method, Object[] args) {
		return switch (method.getName()) {
			case "getName", "toString" -> name;
			case "getPersistentDataContainer" -> data.container();
			case "hashCode" -> name.hashCode();
			case "equals" -> args[0] instanceof World other && other.getName().equals(name);
			case "getSpawnLocation" -> spawn.clone();
			case "getBiome" -> args[0] instanceof Location at ? biomeAt(at.getBlockX(), at.getBlockY(), at.getBlockZ())
					: biomeAt((int) args[0], (int) args[1], (int) args[2]);
			case "setBiome" -> {
				onBiome.accept(args[0] + " " + args[1] + " " + args[2]);
				biomes.put(new Place((int) args[0] >> 2, (int) args[1] >> 2, (int) args[2] >> 2), (Biome) args[3]);
				yield null;
			}
			case "getChunkAt" -> chunk((int) args[0], (int) args[1]);
			case "refreshChunk" -> refreshed.add(args[0] + " " + args[1]);
			case "spawnParticle" -> {
				assertEquals(List.of(0.0, 0.0, 0.0, 0.0), Arrays.asList(args).subList(3, 7));
				Location at = (Location) args[1];
				Object data = switch (args[7]) {
					case Particle.DustOptions dust -> dust.getColor();
					case Particle.Spell spell -> spell.getColor();
					case null, default -> args[7];
				};
				particles.add(args[0] + " " + args[2] + " " + at.getX() + " " + at.getY() + " " + at.getZ() + " " + data);
				yield null;
			}
			case "playSound" -> {
				Location at = (Location) args[0];
				sounds.add(args[1] + " " + args[2] + " " + args[3] + " at " + at.getBlockX() + " " + at.getBlockY() + " " + at.getBlockZ());
				yield null;
			}
			case "getMinHeight" -> -64;
			case "getMaxHeight" -> 320;
			case "getBlockAt" -> args[0] instanceof Location at ? block(at.getBlockX(), at.getBlockY(), at.getBlockZ())
					: block((int) args[0], (int) args[1], (int) args[2]);
			case "getPlayers" -> entities.stream().filter(Player.class::isInstance).toList();
			case "getNearbyEntities" -> entities.stream().filter(entity -> {
				BoundingBox box = (BoundingBox) args[0];
				Location at = entity.getLocation();
				return box.contains(at.getX(), at.getY(), at.getZ());
			}).toList();
			default -> throw new UnsupportedOperationException(method.toString());
		};
	}

	static <T> T proxy(Class<T> type, InvocationHandler handler) {
		return type.cast(Proxy.newProxyInstance(FakeWorld.class.getClassLoader(), new Class<?>[] {type}, handler));
	}
}
