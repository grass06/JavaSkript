package dev.scriptjava;

import java.util.List;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * A chest that players can put things in, and that isn't anywhere in the world. What's in there is saved in the variables,
 * and everyone who opens the one with this name sees the same things.
 */
public final class Storage {
	private final Storages storages;
	private final String name;
	private final Component title;
	private final int rows;
	/** Null when everything can go in. */
	private Predicate<ItemStack> rule;
	private PlayerCallback closeCode;

	Storage(Storages storages, String name, Component title, int rows) {
		Variables.check(name);
		Storages.checkRows(rows);
		this.storages = storages;
		this.name = name;
		this.title = title;
		this.rows = rows;
	}

	private StoredItems stored() {
		return StoredItems.of(name, title, rows, storages.platform());
	}

	/** Shows it to a player. */
	public void open(Player player) {
		StoredItems stored = stored();
		boolean isOpen = storages.open(player, new Storages.Chest(stored.getInventory()) {
			@Override
			boolean accepts(ItemStack item) {
				return rule == null || rule.test(item);
			}

			@Override
			void save() {
				stored.save();
			}

			@Override
			void closed(Player player, boolean isLeaving) {
				stored.save();
				if (closeCode != null) storages.afterClosing("storage", isLeaving, () -> closeCode.run(player));
			}

			@Override
			void stopped(Player player) {
				stored.save();
			}
		});
		if (isOpen) stored.share();
	}

	/** Copies of everything that's in there. */
	public List<ItemStack> items() {
		return stored().items();
	}

	/** Puts something in, also while nobody has it open. When there isn't enough room, nothing happens and it's false. */
	public boolean add(ItemStack item) {
		return stored().add(item);
	}

	/** Takes everything out. */
	public void clear() {
		stored().clear();
	}

	/**
	 * Says what players can put in: {@code accepts(item -> item.getType().isEdible())}. What's in a bundle or in a shulker
	 * box has to fit too. Taking something out always works.
	 */
	public Storage accepts(Predicate<ItemStack> rule) {
		this.rule = rule;
		return this;
	}

	/** Runs when a player closes it or leaves the server. */
	public Storage onClose(PlayerCallback code) {
		closeCode = code;
		return this;
	}
}
