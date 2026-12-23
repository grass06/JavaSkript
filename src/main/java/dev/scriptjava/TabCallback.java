package dev.scriptjava;

import java.util.Collection;
import org.bukkit.command.CommandSender;

/** Says what could come next while someone is typing a command. */
@FunctionalInterface
public interface TabCallback {
	/**
	 * @param args the words after the command so far, the last one is being typed
	 * @return everything that fits there, script.java leaves out what doesn't start with what was typed
	 */
	Collection<String> run(CommandSender sender, String[] args) throws Exception;
}
