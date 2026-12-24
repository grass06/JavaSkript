package dev.scriptjava;

import org.bukkit.command.CommandSender;

/** Code that runs when someone uses a command, and gets the arguments by their names. */
@FunctionalInterface
public interface ArgsCallback {
	/** @param args what was typed after the command, like {@code args.player("target")} */
	void run(CommandSender sender, Args args) throws Exception;
}
