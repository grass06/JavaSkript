package dev.scriptjava;

import org.bukkit.entity.Player;

/** Code that runs when a player does something, like clicking on a button in a {@link Menu}. */
@FunctionalInterface
public interface PlayerCallback {
	void run(Player player) throws Exception;
}
