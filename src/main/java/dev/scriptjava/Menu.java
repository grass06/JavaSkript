package dev.scriptjava;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.IntStream;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * A chest with buttons in it. Nobody can take something out or put something in. The slots count from 0 at the top left,
 * with 9 in a row. It can also change while players look at it.
 */
public final class Menu {
	private static final int ROW = 9;

	/** One chest. The server keeps this with the inventory, so that it can be found again when someone clicks in it. */
	final class Page implements InventoryHolder {
		private final Inventory inventory = platform.createInventory(this, rows * ROW, title);
		private final Map<Integer, MenuClickCallback> clicks = new HashMap<>();

		@Override
		public Inventory getInventory() {
			return inventory;
		}

		private ScriptRuntime runtime() {
			return runtime;
		}

		private void put(int slot, ItemStack item, MenuClickCallback code) {
			inventory.setItem(slot, item);
			if (code == null) clicks.remove(slot);
			else clicks.put(slot, code);
		}

		private List<Integer> emptySlots() {
			return IntStream.range(0, rows * ROW).filter(slot -> inventory.getItem(slot) == null).boxed().toList();
		}

		private Page copy() {
			Page copy = new Page();
			for (int slot = 0; slot < rows * ROW; slot++) copy.put(slot, inventory.getItem(slot), clicks.get(slot));
			return copy;
		}

		/** Right after a click, players can't open or close inventories yet, so the code runs one tick later. */
		void clicked(Player player, int slot, ClickType click) {
			MenuClickCallback code = clicks.get(slot);
			if (code == null || !isRealClick(click)) return;
			runtime.later("menu", 1, () -> {
				if (pageOf(player.getOpenInventory().getTopInventory(), runtime) == this) code.run(player, click);
			});
		}

		/** When a player goes to another page or to another menu, this one opens over it. */
		void closed(Player player, InventoryCloseEvent.Reason reason) {
			if (closeCode == null || reason == InventoryCloseEvent.Reason.OPEN_NEW) return;
			// In the next tick they can open something again. Whoever leaves isn't there any more then.
			if (reason == InventoryCloseEvent.Reason.DISCONNECT) runtime.run("menu", () -> closeCode.run(player));
			else runtime.later("menu", 1, () -> closeCode.run(player));
		}
	}

	private final ScriptRuntime runtime;
	private final Platform platform;
	private final Component title;
	private final int rows;
	/** More than one when a list doesn't fit. */
	private final List<Page> pages = new ArrayList<>();
	private boolean hasList;
	private PlayerCallback closeCode;

	Menu(ScriptRuntime runtime, Platform platform, String title, int rows) {
		if (rows < 1 || rows > 6) throw new IllegalArgumentException("A menu can have 1 to 6 rows, not " + rows + ".");
		this.runtime = runtime;
		this.platform = platform;
		this.title = Script.text(title);
		this.rows = rows;
		pages.add(new Page());
	}

	/** @return the page that this inventory belongs to, or null when it's no menu of this script */
	static Page pageOf(Inventory inventory, ScriptRuntime runtime) {
		return inventory.getHolder(false) instanceof Page page && page.runtime() == runtime ? page : null;
	}

	/** Puts a button in a slot: {@code button(13, Material.BREAD, "<gold>Bread", player -> buy(player))}. */
	public Menu button(int slot, Material icon, String name, PlayerCallback code) {
		return button(slot, platform.item(icon, name), code);
	}

	/** Puts a button in a slot, for code that wants to know how someone clicked: {@code (player, click) -> ...}. */
	public Menu button(int slot, Material icon, String name, MenuClickCallback code) {
		return button(slot, platform.item(icon, name), code);
	}

	/** Puts a button in a slot, with an item that can have more than a name. */
	public Menu button(int slot, ItemStack icon, PlayerCallback code) {
		return button(slot, icon, (player, _) -> code.run(player));
	}

	/** Puts a button in a slot, with an item that can have more than a name, and for code that wants to know how someone clicked. */
	public Menu button(int slot, ItemStack icon, MenuClickCallback code) {
		return put(slot, icon, code);
	}

	/** Puts something in a slot that's only there to look at. With null it's empty. */
	public Menu item(int slot, ItemStack item) {
		return put(slot, item, null);
	}

	private Menu put(int slot, ItemStack item, MenuClickCallback code) {
		if (slot < 0 || slot >= rows * ROW) {
			throw new IllegalArgumentException("There's no slot " + slot + " in this menu. It has 0 to " + (rows * ROW - 1) + ".");
		}
		for (Page page : pages) page.put(slot, item, code);
		return this;
	}

	/**
	 * Puts a button for each of these in the slots that are still empty: {@code list(players(), player -> head(player,
	 * player.getName()), (viewer, player) -> viewer.teleport(player))}. When there are too many, players get arrows in the
	 * last row to go to other pages.
	 *
	 * @param icon makes the item for one of them
	 * @param code gets who clicked, and on which one
	 */
	public <T> Menu list(Collection<T> things, Function<T, ItemStack> icon, PlayerThingCallback<T> code) {
		return list(things, icon, (player, thing, _) -> code.run(player, thing));
	}

	/** Like the other one, for code that wants to know how someone clicked: {@code (player, thing, click) -> ...}. */
	public <T> Menu list(Collection<T> things, Function<T, ItemStack> icon, PlayerTwoThingsCallback<T, ClickType> code) {
		if (hasList) throw new IllegalStateException("There's a list in this menu already. When something changed, make a new menu and open that.");
		hasList = true;
		List<Integer> slots = pages.getFirst().emptySlots();
		if (things.size() > slots.size()) slots = addPages(things.size(), slots);
		Iterator<T> rest = things.iterator();
		for (Page page : pages) {
			for (int slot : slots) {
				if (!rest.hasNext()) break;
				T thing = rest.next();
				page.put(slot, icon.apply(thing), (player, click) -> code.run(player, thing, click));
			}
		}
		return this;
	}

	/** @return the slots that each page has for the list */
	private List<Integer> addPages(int things, List<Integer> empty) {
		int lastRow = (rows - 1) * ROW;
		List<Integer> bottom = empty.stream().filter(slot -> slot >= lastRow).toList();
		List<Integer> slots = rows > 1 ? empty.stream().filter(slot -> slot < lastRow).toList()
				: bottom.size() < 3 ? List.of() : bottom.subList(1, bottom.size() - 1);
		if (bottom.size() < 2 || slots.isEmpty()) {
			throw new IllegalStateException("The list has " + things + " things and doesn't fit in this menu."
					+ " For more pages it needs two empty slots for arrows in the last row, and at least one for the list.");
		}
		int count = Math.ceilDiv(things, slots.size());
		while (pages.size() < count) pages.add(pages.getFirst().copy());
		for (int i = 0; i < count; i++) {
			if (i > 0) addArrow(i, bottom.getFirst(), "previous", i - 1);
			if (i < count - 1) addArrow(i, bottom.getLast(), "next", i + 1);
		}
		return slots;
	}

	/** The game has these words in all languages. */
	private void addArrow(int page, int slot, String which, int target) {
		ItemStack arrow = platform.item(Material.ARROW, "<white><lang:spectatorMenu." + which + "_page>", "<gray>" + (target + 1) + " / " + pages.size());
		pages.get(page).put(slot, arrow, (player, _) -> player.openInventory(pages.get(target).inventory));
	}

	/** Puts this in all slots that are still empty, like glass panes to make it look nicer. */
	public Menu fill(Material material) {
		ItemStack filler = platform.item(material, "");
		filler.editMeta(meta -> meta.setHideTooltip(true));
		for (Page page : pages) page.emptySlots().forEach(slot -> page.inventory.setItem(slot, filler));
		return this;
	}

	/** Runs when a player closes it or leaves the server. It doesn't run when another menu opens. */
	public Menu onClose(PlayerCallback code) {
		closeCode = code;
		return this;
	}

	/** Shows it to a player. */
	public void open(Player player) {
		if (runtime.isRunning()) player.openInventory(pages.getFirst().inventory);
	}

	/** Two fast clicks are two normal ones, and then the game sends a double click as a third one. */
	private static boolean isRealClick(ClickType click) {
		return switch (click) {
			case LEFT, SHIFT_LEFT, RIGHT, SHIFT_RIGHT -> true;
			default -> false;
		};
	}
}
