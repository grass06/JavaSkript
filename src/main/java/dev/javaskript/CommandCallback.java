package dev.javaskript;

import org.bukkit.command.CommandSender;

/** Code that runs when someone uses a command. */
@FunctionalInterface
public interface CommandCallback {
	/** @param args the words after the command */
	void run(CommandSender sender, String[] args) throws Exception;
}
