package dev.scriptjava;

import java.util.HashMap;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * A chest with buttons in it. Nobody can take something out or put something in. The slots count from 0 at the top left,
 * with 9 in a row. It can also change while players look at it.
 */
public final class Menu {
	/** The server keeps this with the inventory, so that the menu can be found again when someone clicks in it. */
	private record Holder(Menu menu) implements InventoryHolder {
		@Override
		public Inventory getInventory() {
			return menu.inventory;
		}
	}

	private final ScriptRuntime runtime;
	private final Inventory inventory;
	private final Map<Integer, MenuClickCallback> clicks = new HashMap<>();

	Menu(ScriptRuntime runtime, Platform platform, String title, int rows) {
		if (rows < 1 || rows > 6) throw new IllegalArgumentException("A menu can have 1 to 6 rows, not " + rows + ".");
		this.runtime = runtime;
		inventory = platform.createInventory(new Holder(this), rows * 9, Script.text(title));
	}

	/** @return the menu that this inventory belongs to, or null when it's no menu of this script */
	static Menu of(Inventory inventory, ScriptRuntime runtime) {
		return inventory.getHolder(false) instanceof Holder(Menu menu) && menu.runtime == runtime ? menu : null;
	}

	/** Puts a button in a slot: {@code button(13, Material.BREAD, "<gold>Bread", player -> buy(player))}. */
	public Menu button(int slot, Material icon, String name, MenuCallback code) {
		return button(slot, Script.item(icon, name), code);
	}

	/** Puts a button in a slot, for code that wants to know how someone clicked: {@code (player, click) -> ...}. */
	public Menu button(int slot, Material icon, String name, MenuClickCallback code) {
		return button(slot, Script.item(icon, name), code);
	}

	/** Puts a button in a slot, with an item that can have more than a name. */
	public Menu button(int slot, ItemStack icon, MenuCallback code) {
		return button(slot, icon, (player, _) -> code.run(player));
	}

	/** Puts a button in a slot, with an item that can have more than a name, and for code that wants to know how someone clicked. */
	public Menu button(int slot, ItemStack icon, MenuClickCallback code) {
		item(slot, icon);
		clicks.put(slot, code);
		return this;
	}

	/** Puts something in a slot that's only there to look at. With null it's empty. */
	public Menu item(int slot, ItemStack item) {
		if (slot < 0 || slot >= inventory.getSize()) {
			throw new IllegalArgumentException("There's no slot " + slot + " in this menu. It has 0 to " + (inventory.getSize() - 1) + ".");
		}
		inventory.setItem(slot, item);
		clicks.remove(slot);
		return this;
	}

	/** Puts this in all slots that are still empty, like glass panes to make it look nicer. */
	public Menu fill(Material material) {
		ItemStack filler = Script.item(material, "");
		filler.editMeta(meta -> meta.setHideTooltip(true));
		for (int slot = inventory.firstEmpty(); slot >= 0; slot = inventory.firstEmpty()) inventory.setItem(slot, filler);
		return this;
	}

	/** Shows it to a player. */
	public void open(Player player) {
		if (runtime.isRunning()) player.openInventory(inventory);
	}

	/** Right after a click, players can't open or close inventories yet, so the code runs one tick later. */
	void clicked(Player player, int slot, ClickType click) {
		MenuClickCallback code = clicks.get(slot);
		if (code == null || !isRealClick(click)) return;
		runtime.later("menu", 1, () -> {
			if (of(player.getOpenInventory().getTopInventory(), runtime) == this) code.run(player, click);
		});
	}

	/** Two fast clicks are two normal ones, and then the game sends a double click as a third one. */
	private static boolean isRealClick(ClickType click) {
		return switch (click) {
			case LEFT, SHIFT_LEFT, RIGHT, SHIFT_RIGHT -> true;
			default -> false;
		};
	}
}
