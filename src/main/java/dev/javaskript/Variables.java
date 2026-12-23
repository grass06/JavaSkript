package dev.javaskript;

import dev.javaskript.internal.PlainData;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;
import org.yaml.snakeyaml.error.MarkedYAMLException;
import org.yaml.snakeyaml.error.YAMLException;

/**
 * Values that all scripts share and that are still there after a reload or restart.
 *
 * <p>Names can have levels, split by dots: {@code vars.set("coins." + player.getUniqueId(), 10)} and then
 * {@code vars.keys("coins")} for every id. A name that starts with {@code -} is only kept in memory and can hold
 * anything. Other names can hold numbers, text, true/false, lists, maps, and Bukkit types like Location and ItemStack.
 *
 * <p>Reading a saved list, location or item gives you a copy. Set the variable again after changing it. It's safe to use
 * from other threads.
 */
public final class Variables {
	private static final String HEADER = "# The variables of all scripts. Only change this file while the server is off.\n";

	/** Saved names have {@link PlainData}, the ones in memory have the value itself. */
	private final TreeMap<String, Object> values = new TreeMap<>();
	private final Object saving = new Object();
	private boolean dirty;

	Variables() {}

	/** Sets a variable, and removes what was under that name. Setting it to null deletes it. */
	public void set(String name, Object value) {
		check(name);
		Object stored = isMemoryOnly(name) ? value : PlainData.of(value, name);
		if (stored == null) {
			delete(name);
			return;
		}
		synchronized (this) {
			boolean changed = !below(name).isEmpty();
			below(name).clear();
			for (int dot = name.lastIndexOf('.'); dot > 0; dot = name.lastIndexOf('.', dot - 1)) {
				changed |= values.remove(name.substring(0, dot)) != null;
			}
			changed |= !stored.equals(values.put(name, stored));
			if (changed && !isMemoryOnly(name)) dirty = true;
		}
	}

	/** Deletes a variable and everything under it: deleting "coins" also deletes "coins.steve". */
	public synchronized void delete(String name) {
		check(name);
		boolean changed = values.remove(name) != null || !below(name).isEmpty();
		below(name).clear();
		if (changed && !isMemoryOnly(name)) dirty = true;
	}

	/** Whether the variable is set, or something under it is. */
	public synchronized boolean has(String name) {
		check(name);
		return values.containsKey(name) || !below(name).isEmpty();
	}

	/** The names one level under this one: with "coins.steve" and "coins.alex" set, "coins" gives alex and steve. */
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

	/** The variable's value, or null when it isn't set. */
	public Object get(String name) {
		check(name);
		Object stored;
		synchronized (this) {
			stored = values.get(name);
		}
		return isMemoryOnly(name) ? stored : PlainData.toValue(stored);
	}

	/** The variable's value, or null when it isn't set. It's an error when it holds another type. */
	public <T> T get(String name, Class<T> type) {
		Object value = get(name);
		if (value == null) return null;
		Object converted = value instanceof Number number ? convert(name, number, type) : value;
		if (!type.isInstance(converted)) throw wrongType(name, value, type);
		return type.cast(converted);
	}

	public int getInt(String name) {
		return getInt(name, 0);
	}

	/** @param fallback what to return when the variable isn't set */
	public int getInt(String name, int fallback) {
		Integer value = get(name, Integer.class);
		return value == null ? fallback : value;
	}

	public long getLong(String name) {
		return getLong(name, 0);
	}

	/** @param fallback what to return when the variable isn't set */
	public long getLong(String name, long fallback) {
		Long value = get(name, Long.class);
		return value == null ? fallback : value;
	}

	public double getDouble(String name) {
		return getDouble(name, 0);
	}

	/** @param fallback what to return when the variable isn't set */
	public double getDouble(String name, double fallback) {
		Double value = get(name, Double.class);
		return value == null ? fallback : value;
	}

	public boolean getBoolean(String name) {
		return getBoolean(name, false);
	}

	/** @param fallback what to return when the variable isn't set */
	public boolean getBoolean(String name, boolean fallback) {
		Boolean value = get(name, Boolean.class);
		return value == null ? fallback : value;
	}

	/** The variable's text, or null when it isn't set. */
	public String getString(String name) {
		return getString(name, null);
	}

	/** @param fallback what to return when the variable isn't set */
	public String getString(String name, String fallback) {
		Object value = get(name);
		if (value == null) return fallback;
		if (value instanceof String || value instanceof Number || value instanceof Boolean) return value.toString();
		throw wrongType(name, value, String.class);
	}

	/** The location, or null when it isn't set or its world isn't loaded. */
	public Location getLocation(String name) {
		return get(name, Location.class);
	}

	/** The item, or null when it isn't set. */
	public ItemStack getItemStack(String name) {
		return get(name, ItemStack.class);
	}

	/** The list, or an empty one when it isn't set. */
	@SuppressWarnings("unchecked")
	public <T> List<T> getList(String name) {
		List<T> value = get(name, List.class);
		return value == null ? new ArrayList<>() : value;
	}

	/** Adds to a number, counting from 0 when it isn't set. Returns the new total, rounded down if it has decimals. */
	public synchronized long add(String name, long amount) {
		Number old = get(name, Number.class);
		if (old == null || isWhole(old)) {
			long total = Math.addExact(old == null ? 0 : old.longValue(), amount);
			set(name, total);
			return total;
		}
		return (long) Math.floor(add(name, (double) amount));
	}

	/** Adds to a number, counting from 0 when it isn't set. Returns the new total. */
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
		synchronized (this) {
			loaded.forEach((name, value) -> {
				if (value != null) values.put(String.valueOf(name), value);
			});
		}
	}

	private static String reason(Exception e) {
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

	/** Whether something changed that isn't saved yet. */
	synchronized boolean isDirty() {
		return dirty;
	}

	private SortedMap<String, Object> below(String name) {
		// A slash comes right after a dot, so this is every name that starts with "name.".
		return values.subMap(name + ".", name + "/");
	}

	private static boolean isMemoryOnly(String name) {
		return name.startsWith("-");
	}

	private static void check(String name) {
		if (name.isEmpty() || name.startsWith(".") || name.endsWith(".") || name.contains("..")) {
			throw new IllegalArgumentException(
					"'" + name + "' isn't a variable name. Put something before and after every dot.");
		}
	}

	private static Object convert(String name, Number number, Class<?> type) {
		if (type == Integer.class) {
			if (isWhole(number) && number.longValue() != number.intValue()) {
				throw new IllegalStateException(
						"Variable '" + name + "' is too big for an int: " + number + ". Use getLong.");
			}
			return number.intValue();
		}
		if (type == Long.class) return number.longValue();
		if (type == Double.class) return number.doubleValue();
		if (type == Float.class) return number.floatValue();
		return number;
	}

	private static boolean isWhole(Number number) {
		return number instanceof Integer || number instanceof Long || number instanceof Short || number instanceof Byte;
	}

	private static IllegalStateException wrongType(String name, Object value, Class<?> wanted) {
		return new IllegalStateException(
				"Variable '" + name + "' holds " + describe(value.getClass()) + ", not " + describe(wanted) + ".");
	}

	private static String describe(Class<?> type) {
		if (Number.class.isAssignableFrom(type)) return "a number";
		if (List.class.isAssignableFrom(type)) return "a list";
		if (Map.class.isAssignableFrom(type)) return "a map";
		if (type == String.class) return "text";
		if (type == Boolean.class) return "true/false";
		return "a " + type.getSimpleName();
	}
}
