package dev.scriptjava;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;

/** What {@link Variables} and {@link PlayerVariables} can both do. */
abstract class AbstractVariables {
	/** Sets a variable. Setting it to null deletes it. */
	public abstract void set(String name, Object value);

	/** Deletes a variable and everything under it: deleting "warps" also deletes "warps.spawn". */
	public abstract void delete(String name);

	/** Whether the variable is set, or something under it is. */
	public abstract boolean has(String name);

	/** The names one level under this one: with "warps.spawn" and "warps.arena" set, "warps" gives arena and spawn. */
	public abstract List<String> keys(String name);

	/** The variable's value, or null when it isn't set. */
	public abstract Object get(String name);

	/** The variable's value, or null when it isn't set. It's an error when it holds another type. */
	public abstract <T> T get(String name, Class<T> type);

	/** Adds to a number, counting from 0 when it isn't set. Returns the new total, rounded down if it has decimals. */
	public abstract long add(String name, long amount);

	/** Adds to a number, counting from 0 when it isn't set. Returns the new total. */
	public abstract double add(String name, double amount);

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
	public abstract String getString(String name, String fallback);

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
}
