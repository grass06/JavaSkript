package dev.scriptjava;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventPriority;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/** The chests of a script that players can put things in. */
final class Storages {
	private static final int ROW = 9;
	/** So often, what's in the open ones is saved too. */
	private static final long SAVE_TICKS = 60 * 20;

	/** One that a player has open. */
	abstract static class Chest {
		final Inventory inventory;

		Chest(Inventory inventory) {
			this.inventory = inventory;
		}

		abstract boolean accepts(ItemStack item);

		void save() {}

		abstract void closed(Player player, boolean isLeaving);

		/** The script goes away, so its code can't run any more. */
		abstract void stopped(Player player);
	}

	private final ScriptRuntime script;
	private final Map<HumanEntity, Chest> open = new HashMap<>();

	Storages(ScriptRuntime script) {
		this.script = script;
		script.listen(InventoryClickEvent.class, EventPriority.LOWEST, event -> {
			Chest chest = chestOf(event.getWhoClicked(), event.getInventory());
			if (chest != null) check(event, chest, whatGoesIn(event));
		});
		script.listen(InventoryDragEvent.class, EventPriority.LOWEST, event -> {
			Chest chest = chestOf(event.getWhoClicked(), event.getInventory());
			if (chest != null && event.getRawSlots().stream().anyMatch(slot -> slot < chest.inventory.getSize())) check(event, chest, event.getOldCursor());
		});
		script.listen(InventoryCloseEvent.class, EventPriority.MONITOR, event -> {
			Chest chest = chestOf(event.getPlayer(), event.getInventory());
			if (chest == null) return;
			open.remove(event.getPlayer());
			chest.closed((Player) event.getPlayer(), event.getReason() == InventoryCloseEvent.Reason.DISCONNECT);
		});
		script.every("storage", SAVE_TICKS, _ -> open.values().forEach(Chest::save));
	}

	static void checkRows(int rows) {
		if (rows < 1 || rows > 6) throw new IllegalArgumentException("There can be 1 to 6 rows, not " + rows + ".");
	}

	Platform platform() {
		return script.platform();
	}

	/** Null when it's something else. */
	private Chest chestOf(HumanEntity player, Inventory inventory) {
		Chest chest = open.get(player);
		return chest != null && chest.inventory.equals(inventory) ? chest : null;
	}

	/** What a click would put in the chest, or null. */
	private static ItemStack whatGoesIn(InventoryClickEvent event) {
		boolean isInside = event.getRawSlot() >= 0 && event.getRawSlot() < event.getInventory().getSize();
		return switch (event.getClick()) {
			case SHIFT_LEFT, SHIFT_RIGHT -> isInside ? null : event.getCurrentItem();
			case NUMBER_KEY -> isInside ? event.getWhoClicked().getInventory().getItem(event.getHotbarButton()) : null;
			case SWAP_OFFHAND -> isInside ? event.getWhoClicked().getInventory().getItemInOffHand() : null;
			case DOUBLE_CLICK -> null;
			default -> isInside ? event.getCursor() : null;
		};
	}

	private void check(Cancellable event, Chest chest, ItemStack item) {
		if (event.isCancelled() || item == null || item.isEmpty()) return;
		// When there's a mistake in the rule, the item stays out.
		event.setCancelled(true);
		if (accepts(chest, item)) event.setCancelled(false);
	}

	private boolean accepts(Chest chest, ItemStack item) {
		return chest.accepts(item) && platform().itemsIn(item).stream().allMatch(inside -> accepts(chest, inside));
	}

	/** @return whether it's open. Another plugin can say no */
	boolean open(Player player, Chest chest) {
		if (!script.isRunning() || player.openInventory(chest.inventory) == null) return false;
		open.put(player, chest);
		return true;
	}

	/** In the next tick, players can open something again. Whoever leaves isn't there any more then. */
	void afterClosing(String where, boolean isLeaving, TaskCallback code) {
		if (isLeaving) script.run(where, code);
		else script.later(where, 1, code);
	}

	/** Opens an empty one, and gives the code what's in there at the end. */
	void ask(Player player, Component title, int rows, ThingCallback<List<ItemStack>> code) {
		checkRows(rows);
		Inventory inventory = platform().createInventory(null, rows * ROW, title);
		boolean isOpen = open(player, new Chest(inventory) {
			@Override
			boolean accepts(ItemStack item) {
				return true;
			}

			@Override
			void closed(Player player, boolean isLeaving) {
				List<ItemStack> items = items(inventory);
				if (isLeaving) player.give(items);
				else afterClosing("askForItems", false, () -> code.run(items));
			}

			@Override
			void stopped(Player player) {
				player.give(items(inventory));
			}
		});
		if (!isOpen) script.later("askForItems", 1, () -> code.run(List.of()));
	}

	private static List<ItemStack> items(Inventory inventory) {
		return IntStream.range(0, inventory.getSize()).mapToObj(inventory::getItem).filter(item -> item != null && !item.isEmpty()).toList();
	}

	void closeAll() {
		Map<HumanEntity, Chest> all = Map.copyOf(open);
		open.clear();
		all.forEach((player, chest) -> {
			chest.stopped((Player) player);
			player.closeInventory();
		});
	}
}
