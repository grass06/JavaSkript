package dev.scriptjava;

import org.bukkit.entity.Player;

/** Code that runs when a player clicks on a button in a {@link Menu}. */
@FunctionalInterface
public interface MenuCallback {
	void run(Player player) throws Exception;
}
