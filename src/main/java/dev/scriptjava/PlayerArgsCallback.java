package dev.scriptjava;

import org.bukkit.entity.Player;

/** Code that runs when a player uses a command, and gets the arguments by their names. */
@FunctionalInterface
public interface PlayerArgsCallback {
	/** @param args what was typed after the command, like {@code args.player("target")} */
	void run(Player player, Args args) throws Exception;
}
