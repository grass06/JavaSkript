package dev.scriptjava;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;

/** Variables of anything: {@code vars} has the shared ones, and {@code vars.of(...)} the ones of a player, an item or a block. */
public abstract class AnyVariables {
	AnyVariables() {}

	/** Runs code with the variables that really hold this one, and the name that it has there. */
	abstract <T> T with(String name, BiFunction<Variables, String, T> code);

	/** Sets a variable. Setting it to null deletes it. */
	public void set(String name, Object value) {
		with(name, (all, fullName) -> {
			all.set(fullName, value);
			return null;
		});
	}

	/** Deletes a variable and everything under it: deleting "warps" also deletes "warps.spawn". */
	public void delete(String name) {
		with(name, (all, fullName) -> {
			all.delete(fullName);
			return null;
		});
	}

	/** Whether the variable is set, or something under it is. */
	public boolean has(String name) {
		return with(name, Variables::has);
	}

	/** The names one level under this one: with "warps.spawn" and "warps.arena" set, "warps" gives arena and spawn. */
	public List<String> keys(String name) {
		return with(name, Variables::keys);
	}

	/** The variable's value, or null when it isn't set. */
	public Object get(String name) {
		return with(name, (all, fullName) -> all.get(fullName));
	}

	/**
	 * The variable's value, or null when it isn't set: {@code vars.get("winner", UUID.class)}. It's an error when it holds
	 * another type. Players who aren't online are null too.
	 */
	public <T> T get(String name, Class<T> type) {
		return with(name, (all, fullName) -> all.get(fullName, type));
	}

	/** @param fallback what to return when the variable isn't set */
	public <T> T get(String name, Class<T> type, T fallback) {
		T value = get(name, type);
		return value == null ? fallback : value;
	}

	/** Adds to a number, counting from 0 when it isn't set. Returns the new total, rounded down if it has decimals. */
	public long add(String name, long amount) {
		return with(name, (all, fullName) -> all.add(fullName, amount));
	}

	/** Adds to a number, counting from 0 when it isn't set. Returns the new total. */
	public double add(String name, double amount) {
		return with(name, (all, fullName) -> all.add(fullName, amount));
	}

	public int getInt(String name) {
		return getInt(name, 0);
	}

	/** @param fallback what to return when the variable isn't set */
	public int getInt(String name, int fallback) {
		return get(name, Integer.class, fallback);
	}

	public long getLong(String name) {
		return getLong(name, 0);
	}

	/** @param fallback what to return when the variable isn't set */
	public long getLong(String name, long fallback) {
		return get(name, Long.class, fallback);
	}

	public double getDouble(String name) {
		return getDouble(name, 0);
	}

	/** @param fallback what to return when the variable isn't set */
	public double getDouble(String name, double fallback) {
		return get(name, Double.class, fallback);
	}

	public boolean getBoolean(String name) {
		return getBoolean(name, false);
	}

	/** @param fallback what to return when the variable isn't set */
	public boolean getBoolean(String name, boolean fallback) {
		return get(name, Boolean.class, fallback);
	}

	/** The variable's text, or null when it isn't set. */
	public String getString(String name) {
		return getString(name, null);
	}

	/** @param fallback what to return when the variable isn't set */
	public String getString(String name, String fallback) {
		return with(name, (all, fullName) -> all.getString(fullName, fallback));
	}

	/** The location, or null when it isn't set or its world isn't loaded. */
	public Location getLocation(String name) {
		return getLocation(name, null);
	}

	/** @param fallback what to return when the variable isn't set, or its world isn't loaded */
	public Location getLocation(String name, Location fallback) {
		return get(name, Location.class, fallback);
	}

	/** The item, or null when it isn't set. */
	public ItemStack getItemStack(String name) {
		return getItemStack(name, null);
	}

	/** @param fallback what to return when the variable isn't set */
	public ItemStack getItemStack(String name, ItemStack fallback) {
		return get(name, ItemStack.class, fallback);
	}

	/** The list, or an empty one when it isn't set. */
	@SuppressWarnings("unchecked")
	public <T> List<T> getList(String name) {
		List<T> value = get(name, List.class);
		return value == null ? new ArrayList<>() : value;
	}

	/**
	 * The list, or an empty one when it isn't set, for things that are saved as text or a map, like ids and records: {@code
	 * vars.getList("team", UUID.class)}. With {@code Player.class} it only has the ones who are online.
	 */
	public <T> List<T> getList(String name, Class<T> type) {
		return with(name, (all, fullName) -> all.getList(fullName, type));
	}

	/** The map, or an empty one when it isn't set: {@code vars.getMap("prices", Material.class, Double.class)}. */
	public <K, V> Map<K, V> getMap(String name, Class<K> keys, Class<V> values) {
		return with(name, (all, fullName) -> all.getMap(fullName, keys, values));
	}
}
