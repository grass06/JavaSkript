package dev.scriptjava;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/** What's in a storage. While someone has it open, all scripts use the same one of these. */
final class StoredItems implements InventoryHolder {
	private static final int ROW = 9;
	private static final Map<String, StoredItems> OPEN = new HashMap<>();

	private final String name;
	private final Inventory inventory;
	/** What doesn't fit, because it had more rows before. */
	private final Map<Integer, ItemStack> rest = new TreeMap<>();

	private StoredItems(String name, Component title, int rows, Platform platform) {
		this.name = name;
		inventory = platform.createInventory(this, rows * ROW, title);
		Map<Integer, ItemStack> saved = Script.vars.getMap(name, Integer.class, ItemStack.class);
		saved.forEach((slot, item) -> {
			if (slot < rows * ROW) inventory.setItem(slot, item);
		});
		saved.forEach((slot, item) -> {
			if (slot < rows * ROW) return;
			int empty = inventory.firstEmpty();
			if (empty < 0) rest.put(slot, item);
			else inventory.setItem(empty, item);
		});
	}

	static StoredItems of(String name, Component title, int rows, Platform platform) {
		OPEN.values().removeIf(stored -> stored.inventory.getViewers().isEmpty());
		StoredItems open = OPEN.get(name);
		return open != null ? open : new StoredItems(name, title, rows, platform);
	}

	/** Someone has it open now. */
	void share() {
		OPEN.put(name, this);
	}

	@Override
	public Inventory getInventory() {
		return inventory;
	}

	List<ItemStack> items() {
		return Stream.concat(inside().values().stream(), rest.values().stream().map(ItemStack::clone)).toList();
	}

	/** Copies of the items that players can see, by their slots. */
	private Map<Integer, ItemStack> inside() {
		Map<Integer, ItemStack> inside = new TreeMap<>();
		for (int slot = 0; slot < inventory.getSize(); slot++) {
			ItemStack item = inventory.getItem(slot);
			if (item != null && !item.isEmpty()) inside.put(slot, item.clone());
		}
		return inside;
	}

	/** @return false when there isn't enough room. Then nothing changes */
	boolean add(ItemStack item) {
		Map<Integer, ItemStack> before = inside();
		if (inventory.addItem(item.clone()).isEmpty()) {
			save();
			return true;
		}
		for (int slot = 0; slot < inventory.getSize(); slot++) inventory.setItem(slot, before.get(slot));
		return false;
	}

	void clear() {
		rest.clear();
		inventory.clear();
		save();
	}

	void save() {
		Map<Integer, ItemStack> items = inside();
		items.putAll(rest);
		// Not delete, because that would also delete the ones of players, which start with the same name.
		if (!items.isEmpty() || Script.vars.has(name)) Script.vars.set(name, items);
	}
}
