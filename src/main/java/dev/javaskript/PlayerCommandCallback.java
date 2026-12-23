package dev.javaskript;

import org.bukkit.entity.Player;

/** Code that runs when a player uses a command. */
@FunctionalInterface
public interface PlayerCommandCallback {
	/** @param args the words after the command */
	void run(Player player, String[] args) throws Exception;
}
