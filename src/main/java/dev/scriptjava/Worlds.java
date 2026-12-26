package dev.scriptjava;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.block.Biome;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/** The worlds that scripts make, next to the three that every server has. */
final class Worlds implements Listener {
	/** Without these a server doesn't work. */
	private static final Set<String> MAIN = Set.of("overworld", "the_nether", "the_end");
	/** Has the id of a world, and two can't have the same one. */
	private static final Path ID_FILE = Path.of("data", "paper", "metadata.dat");
	private static final NamespacedKey LEFT_IN = new NamespacedKey(Marks.NAMESPACE, "left-in");

	/** The ids of the ones that are loaded. */
	private static final Set<UUID> OURS = new HashSet<>();

	/** Nothing, but a few stones to stand on. */
	private static final class Nothing extends ChunkGenerator {
		private static final int GROUND = 64;

		private final Biome biome;

		private Nothing(Biome biome) {
			this.biome = biome;
		}

		@Override
		public void generateNoise(WorldInfo world, Random random, int chunkX, int chunkZ, ChunkData chunk) {
			for (int x = 0; x < 16; x++) {
				for (int z = 0; z < 16; z++) {
					if (Math.abs(chunkX * 16 + x) <= 2 && Math.abs(chunkZ * 16 + z) <= 2) chunk.setBlock(x, GROUND, z, Material.STONE);
				}
			}
		}

		@Override
		public Location getFixedSpawnLocation(World world, Random random) {
			return new Location(world, 0, GROUND + 1, 0);
		}

		@Override
		public BiomeProvider getDefaultBiomeProvider(WorldInfo world) {
			return new BiomeProvider() {
				@Override
				public Biome getBiome(WorldInfo world, int x, int y, int z) {
					return biome;
				}

				@Override
				public List<Biome> getBiomes(WorldInfo world) {
					return List.of(biome);
				}
			};
		}
	}

	/** Paper's own setting for this keeps the dragon away. Otherwise it comes to every world that's like the end. */
	private static final String NO_DRAGON = """
			_version: 31
			entities:
			  spawning:
			    scan-for-legacy-ender-dragon: false
			""";

	static World empty(String name, Biome biome) {
		return open(flat(creator(name)).generator(new Nothing(biome)));
	}

	/** Without any ground of its own. The biome in there is the only one that wouldn't get its plants. */
	private static WorldCreator flat(WorldCreator creator) {
		return creator.type(WorldType.FLAT).generatorSettings("{\"biome\":\"minecraft:the_void\",\"layers\":[]}");
	}

	static World terrain(String name, World.Environment like, TerrainGenerator generator, Consumer<String> log) {
		WorldCreator creator = creator(name).environment(like).generator(generator);
		World world = Bukkit.getWorld(creator.key());
		if (world != null && world.getEnvironment() == like && world.getGenerator() instanceof TerrainGenerator older) {
			older.use(generator);
			return open(creator);
		}
		// Until now, it was one of another kind.
		if (world != null) close(world, name, true);
		// A map that someone puts next to the main world is as good as one that's already in there.
		if (Files.exists(folder(creator.key())) || Files.exists(Bukkit.getWorldContainer().toPath().resolve(name))) return open(creator);

		keepDragonAway(creator);
		world = open(creator);
		if (generator.makes(world)) return world;
		// Paper 26.4 forgets to ask for the ground of normal worlds. In flat ones, ore would be higher than usual.
		delete(name);
		keepDragonAway(creator);
		world = open(flat(creator));
		if (!generator.makes(world)) {
			log.accept("This version of Paper can't change the ground of worlds like the nether or the end, so " + name + " has the usual one.");
		}
		return world;
	}

	private static void keepDragonAway(WorldCreator creator) {
		if (creator.environment() != World.Environment.THE_END) return;
		Path settings = folder(creator.key()).resolve("paper-world.yml");
		try {
			Files.createDirectories(settings.getParent());
			Files.writeString(settings, NO_DRAGON);
		} catch (IOException e) {
			throw new UncheckedIOException("Can't write " + settings + ": " + e.getMessage(), e);
		}
	}

	static World flat(String name) {
		return open(creator(name).type(WorldType.FLAT).generateStructures(false));
	}

	static World normal(String name, World.Environment like) {
		return open(creator(name).environment(like));
	}

	static World copy(String from, String to) {
		WorldCreator creator = creator(to);
		World original = Bukkit.getWorld(from);
		if (original == null) {
			throw new IllegalArgumentException("There's no world called '" + from + "' now. Load it first, for example with emptyWorld(\"" + from + "\").");
		}
		if (original.getKey().equals(creator.key())) throw new IllegalArgumentException("A copy of '" + from + "' needs another name.");
		delete(to);
		original.save(true);
		Path folder = folder(creator.key());
		try {
			copyFiles(original.getWorldPath(), folder);
		} catch (IOException e) {
			throw new UncheckedIOException("Can't copy the world " + from + ": " + e.getMessage(), e);
		}
		return open(creator.environment(original.getEnvironment()).generator(original.getGenerator()).biomeProvider(original.getBiomeProvider()));
	}

	static void delete(String name) {
		NamespacedKey key = creator(name).key();
		checkMoment();
		World world = Bukkit.getWorld(key);
		if (world != null) close(world, name, false);
		try {
			deleteFiles(folder(key));
		} catch (IOException e) {
			throw new UncheckedIOException("Can't delete all files of the world " + name + ": " + e.getMessage(), e);
		}
	}

	/** Players who are in there go to the spawn. */
	private static void close(World world, String name, boolean save) {
		checkMoment();
		world.getPlayers().forEach(Worlds::bringToSpawn);
		if (!Bukkit.unloadWorld(world, save)) {
			List<String> players = world.getPlayers().stream().map(Player::getName).toList();
			throw new IllegalStateException("Can't close the world " + name + ". "
					+ (players.isEmpty() ? "Another plugin still needs it." : "These players can't leave it: " + String.join(", ", players) + "."));
		}
		OURS.remove(world.getUID());
	}

	private static WorldCreator creator(String name) {
		if (!name.matches("[\\w-]+")) {
			throw new IllegalArgumentException("'" + name + "' can't be the name of a world. Use letters, numbers, - and _.");
		}
		WorldCreator creator = new WorldCreator(name);
		if (MAIN.contains(creator.key().getKey())) {
			throw new IllegalArgumentException("The server itself needs the world " + name + ". Take another name.");
		}
		return creator;
	}

	/** Loads the world, or makes it when there's none with this name yet. */
	private static World open(WorldCreator creator) {
		World world = Bukkit.getWorld(creator.key());
		if (world == null) {
			checkMoment();
			world = Bukkit.createWorld(creator);
			if (world == null) throw new IllegalStateException("The server can't make the world " + creator.name() + ".");
		}
		OURS.add(world.getUID());
		return world;
	}

	private static void checkMoment() {
		if (!Bukkit.isPrimaryThread()) {
			throw new IllegalStateException("Worlds can only come and go on the main thread. Go back to it with sync(() -> ...).");
		}
		if (Bukkit.isTickingWorlds()) {
			throw new IllegalStateException("Worlds can't come and go in the middle of this event. Do it right after it, with later(1, () -> ...).");
		}
	}

	private static Path folder(NamespacedKey world) {
		return Bukkit.getServer().getLevelDirectory().resolve("dimensions").resolve(world.getNamespace()).resolve(world.getKey());
	}

	private static void bringToSpawn(Player player) {
		if (player.isDead()) player.spigot().respawn();
		// Nobody can go to another world while someone sits on them.
		player.eject();
		player.teleport(Bukkit.getWorlds().getFirst().getSpawnLocation());
	}

	static void copyFiles(Path from, Path to) throws IOException {
		try (Stream<Path> files = Files.walk(from)) {
			for (Path file : files.toList()) {
				Path inside = from.relativize(file);
				if (inside.equals(ID_FILE)) continue;
				Path copy = to.resolve(inside);
				if (Files.isDirectory(file)) Files.createDirectories(copy);
				else Files.copy(file, copy);
			}
		}
	}

	static void deleteFiles(Path folder) throws IOException {
		if (Files.notExists(folder)) return;
		try (Stream<Path> files = Files.walk(folder)) {
			for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
		}
	}

	/**
	 * When someone comes back and their world is gone, the server puts them at the same place in the main world. That can be
	 * inside a mountain, so this remembers where they were.
	 */
	@EventHandler(priority = EventPriority.MONITOR)
	public void onQuit(PlayerQuitEvent event) {
		rememberWorld(event.getPlayer());
	}

	static void rememberWorld(Player player) {
		UUID world = player.getWorld().getUID();
		if (OURS.contains(world)) player.getPersistentDataContainer().set(LEFT_IN, PersistentDataType.STRING, world.toString());
	}

	/** Before the code of scripts, which may bring them somewhere else. */
	@EventHandler(priority = EventPriority.LOWEST)
	public void onJoin(PlayerJoinEvent event) {
		PersistentDataContainer data = event.getPlayer().getPersistentDataContainer();
		String world = data.get(LEFT_IN, PersistentDataType.STRING);
		if (world == null) return;
		data.remove(LEFT_IN);
		if (Bukkit.getWorld(UUID.fromString(world)) == null) bringToSpawn(event.getPlayer());
	}
}
