package dev.scriptjava;

import dev.scriptjava.internal.PlainData;
import dev.scriptjava.internal.TypedValue;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.bukkit.Chunk;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.yaml.snakeyaml.error.MarkedYAMLException;
import org.yaml.snakeyaml.error.YAMLException;

/**
 * Values that all scripts share and that are still there after a reload or restart. {@code vars.of(player)} has the ones
 * of a player, and items, entities, blocks, chunks and worlds have their own too.
 *
 * <p>Names can have levels, split by dots: {@code vars.set("warps.spawn", location)} and then {@code vars.keys("warps")}
 * for the names of all warps. A name that starts with {@code -} is only kept in memory and can hold anything. Other names
 * can hold numbers, text, true/false, lists, maps, records, enums, ids, players, times, and Bukkit types like Location and
 * ItemStack.
 *
 * <p>Reading a saved list, location or item gives you a copy. Set the variable again after changing it. It's safe to use
 * from other threads.
 */
public final class Variables extends AnyVariables {
	private static final String HEADER = "# The variables of all scripts. Only change this file while the server is off.\n";

	/** Saved names have {@link PlainData}, the ones in memory have the value itself. */
	private final TreeMap<String, Object> values = new TreeMap<>();
	private final Object saving = new Object();
	private boolean dirty;

	Variables() {}

	/** The variables of one player: {@code vars.of(player).add("coins", 5)}. Every player has their own. */
	public PlayerVariables of(OfflinePlayer player) {
		return new PlayerVariables(this, player.getUniqueId());
	}

	/** The variables of one player: {@code vars.of(player).add("coins", 5)}. Every player has their own. */
	public PlayerVariables of(Player player) {
		return of((OfflinePlayer) player);
	}

	/**
	 * The variables of an item: {@code vars.of(sword).add("kills", 1)}. They stay with it wherever it goes. Two items only
	 * stack when they have the same ones.
	 */
	public AnyVariables of(ItemStack item) {
		return ThingVariables.of(item);
	}

	/** The variables of a mob or something else that isn't a block: {@code vars.of(wolf).set("owner", player)}. */
	public AnyVariables of(Entity entity) {
		return entity instanceof Player player ? of(player) : ThingVariables.of(entity);
	}

	/**
	 * The variables of a block: {@code vars.of(chest).set("owner", player)}. They're gone when it breaks or becomes another
	 * block, and a piston takes them along.
	 */
	public AnyVariables of(Block block) {
		return BlockVariables.of(block);
	}

	/** The variables of a chunk: {@code vars.of(player.getChunk()).set("owner", player)}. */
	public AnyVariables of(Chunk chunk) {
		return ThingVariables.of(chunk);
	}

	/** The variables of a world: {@code vars.of(world).set("pvp", false)}. They're gone when someone deletes the world. */
	public AnyVariables of(World world) {
		return ThingVariables.of(world);
	}

	/**
	 * The players with the highest numbers in one of their own variables, the highest first:
	 * {@code for (TopPlayer top : vars.top("coins", 10)) send(player, top.place() + ". " + top.name() + ": " + top.value())}.
	 */
	public List<TopPlayer> top(String name, int count) {
		check(name);
		List<Map.Entry<UUID, Number>> numbers = new ArrayList<>();
		synchronized (this) {
			for (String key : keys(firstPart(name))) {
				UUID player = toId(key);
				if (player != null && get(PlayerVariables.fullName(name, player)) instanceof Number number) {
					numbers.add(Map.entry(player, number));
				}
			}
		}
		numbers.sort(Map.Entry.comparingByValue(
				Comparator.comparingDouble(Number::doubleValue).thenComparingLong(Number::longValue).reversed()));
		return IntStream.range(0, Math.min(count, numbers.size()))
				.mapToObj(i -> new TopPlayer(i + 1, numbers.get(i).getKey(), numbers.get(i).getValue())).toList();
	}

	/** The id that's written like this, or null when it's something else. */
	private static UUID toId(String text) {
		try {
			UUID id = UUID.fromString(text);
			// It also understands 1-1-1-1-1.
			return id.toString().equals(text) ? id : null;
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	@Override
	<T> T with(String name, BiFunction<Variables, String, T> code) {
		return code.apply(this, name);
	}

	@Override
	public void set(String name, Object value) {
		check(name);
		Object stored = isMemoryOnly(name) ? value : PlainData.of(value, name);
		if (stored == null) {
			delete(name);
			return;
		}
		synchronized (this) {
			if (!stored.equals(values.put(name, stored)) && !isMemoryOnly(name)) dirty = true;
		}
	}

	@Override
	public synchronized void delete(String name) {
		check(name);
		boolean changed = values.remove(name) != null || !below(name).isEmpty();
		below(name).clear();
		if (changed && !isMemoryOnly(name)) dirty = true;
	}

	@Override
	public synchronized boolean has(String name) {
		check(name);
		return values.containsKey(name) || !below(name).isEmpty();
	}

	@Override
	public synchronized List<String> keys(String name) {
		check(name);
		int start = name.length() + 1;
		TreeSet<String> keys = new TreeSet<>();
		for (String key : below(name).keySet()) {
			int end = key.indexOf('.', start);
			keys.add(end < 0 ? key.substring(start) : key.substring(start, end));
		}
		return new ArrayList<>(keys);
	}

	@Override
	public Object get(String name) {
		check(name);
		Object stored;
		synchronized (this) {
			stored = values.get(name);
		}
		return isMemoryOnly(name) ? stored : PlainData.toValue(stored);
	}

	@Override
	public <T> T get(String name, Class<T> type) {
		return type.cast(TypedValue.ofVariable(name).to(type, get(name)));
	}

	@Override
	public <T> List<T> getList(String name, Class<T> type) {
		return TypedValue.ofVariable(name).toList(type, get(name));
	}

	@Override
	public <K, V> Map<K, V> getMap(String name, Class<K> keys, Class<V> values) {
		return TypedValue.ofVariable(name).toMap(keys, values, get(name));
	}

	@Override
	public String getString(String name, String fallback) {
		Object value = get(name);
		if (value == null) return fallback;
		if (value instanceof String || value instanceof Number || value instanceof Boolean) return value.toString();
		throw TypedValue.ofVariable(name).wrongType(value, String.class);
	}

	@Override
	public synchronized long add(String name, long amount) {
		Number old = get(name, Number.class);
		if (old == null || TypedValue.isWhole(old)) {
			long total = Math.addExact(old == null ? 0 : old.longValue(), amount);
			set(name, total);
			return total;
		}
		return (long) Math.floor(add(name, (double) amount));
	}

	@Override
	public synchronized double add(String name, double amount) {
		double total = getDouble(name) + amount;
		set(name, total);
		return total;
	}

	/** Reads the saved variables. A file that can't be understood is copied first, because saving will replace it. */
	void load(Path file, Consumer<String> warn) throws IOException {
		if (Files.notExists(file)) return;
		Map<?, ?> loaded;
		try {
			loaded = PlainData.fromYaml(Files.readString(file));
		} catch (YAMLException | CharacterCodingException e) {
			Path copy = file.resolveSibling(file.getFileName() + ".broken-" + System.currentTimeMillis());
			Files.copy(file, copy);
			warn.accept(file.getFileName() + " can't be read (" + reason(e) + "), so the scripts start without their"
					+ " saved variables. The file is kept as " + copy.getFileName() + ".");
			return;
		}
		add(loaded);
	}

	/** Adds what {@link #saveToString} gave. */
	void loadFromString(String text) {
		add(PlainData.fromYaml(text));
	}

	private synchronized void add(Map<?, ?> loaded) {
		loaded.forEach((name, value) -> {
			if (value != null) values.put(String.valueOf(name), value);
		});
	}

	/** Why a YAML file can't be read, in a few words. */
	static String reason(Exception e) {
		if (e instanceof MarkedYAMLException marked && marked.getProblemMark() != null) {
			return "line " + (marked.getProblemMark().getLine() + 1) + ": " + marked.getProblem();
		}
		return e instanceof CharacterCodingException ? "it isn't UTF-8 text" : e.getMessage();
	}

	/** Writes the new file next to the old one and then swaps them, so a crash can't leave half a file. */
	void save(Path file) throws IOException {
		synchronized (saving) {
			Map<String, Object> saved;
			synchronized (this) {
				saved = savedValues();
				dirty = false;
			}
			try {
				Files.createDirectories(file.toAbsolutePath().getParent());
				Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
				Files.writeString(temporary, HEADER + PlainData.toYaml(saved));
				replace(file, temporary);
			} catch (IOException | RuntimeException e) {
				synchronized (this) {
					dirty = true;
				}
				throw e;
			}
		}
	}

	private static void replace(Path file, Path replacement) throws IOException {
		try {
			Files.move(replacement, file, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(replacement, file, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/** What {@link #save} writes. */
	String saveToString() {
		return PlainData.toYaml(savedValues());
	}

	private synchronized Map<String, Object> savedValues() {
		Map<String, Object> saved = new TreeMap<>(values);
		saved.keySet().removeIf(Variables::isMemoryOnly);
		return saved;
	}

	synchronized boolean isEmpty() {
		return values.isEmpty();
	}

	/** Whether something changed that isn't saved yet. */
	synchronized boolean isDirty() {
		return dirty;
	}

	private SortedMap<String, Object> below(String name) {
		// A slash comes right after a dot, so this is every name that starts with "name.".
		return values.subMap(name + ".", name + "/");
	}

	static boolean isMemoryOnly(String name) {
		return name.startsWith("-");
	}

	/** The part before the first dot. */
	static String firstPart(String name) {
		int dot = name.indexOf('.');
		return dot < 0 ? name : name.substring(0, dot);
	}

	static void check(String name) {
		if (name.isEmpty() || name.startsWith(".") || name.endsWith(".") || name.contains("..")) {
			throw new IllegalArgumentException(
					"'" + name + "' isn't a variable name. Put something before and after every dot.");
		}
	}
}
