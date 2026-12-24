package dev.scriptjava;

import org.bukkit.entity.Player;

/** What a placeholder has for a player. */
@FunctionalInterface
public interface PlayerPlaceholderCallback {
	/** @return a number, text with MiniMessage colours, or anything else that can be text. Null is empty text */
	Object value(Player player) throws Exception;
}
