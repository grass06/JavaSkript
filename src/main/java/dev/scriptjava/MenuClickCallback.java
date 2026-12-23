package dev.scriptjava;

import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;

/** Code that runs when a player clicks on a button in a {@link Menu}, and that wants to know how they clicked. */
@FunctionalInterface
public interface MenuClickCallback {
	/** @param click left or right, with or without shift: {@code if (click.isRightClick()) ...} */
	void run(Player player, ClickType click) throws Exception;
}
