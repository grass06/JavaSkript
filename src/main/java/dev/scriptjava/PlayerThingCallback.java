package dev.scriptjava;

import org.bukkit.entity.Player;

/** Code that runs when a player does something with something else, like hitting a mob: {@code (player, mob) -> ...}. */
@FunctionalInterface
public interface PlayerThingCallback<T> {
	void run(Player player, T thing) throws Exception;
}
