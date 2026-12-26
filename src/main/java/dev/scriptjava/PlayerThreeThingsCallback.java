package dev.scriptjava;

import org.bukkit.entity.Player;

/** Like {@link PlayerThingCallback}, for code that wants to know everything: {@code (player, mob, level, event) -> ...}. */
@FunctionalInterface
public interface PlayerThreeThingsCallback<A, B, C> {
	void run(Player player, A first, B second, C third) throws Exception;
}
