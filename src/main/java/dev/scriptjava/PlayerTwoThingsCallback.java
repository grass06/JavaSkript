package dev.scriptjava;

import org.bukkit.entity.Player;

/** Like {@link PlayerThingCallback}, for code that wants to know more: {@code (player, mob, event) -> ...}. */
@FunctionalInterface
public interface PlayerTwoThingsCallback<A, B> {
	void run(Player player, A first, B second) throws Exception;
}
