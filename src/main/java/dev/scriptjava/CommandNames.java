package dev.scriptjava;

import com.mojang.brigadier.tree.CommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;

/** Gives the commands of scripts their names, and gives the names back to who had them when the script is gone. */
final class CommandNames {
	private static final String PREFIX = "script.java:";

	/** The server's commands by name. */
	interface Known {
		/** @return null when there's none with this name */
		CommandNode<CommandSourceStack> get(String name);

		/** Replaces the one that has the same name. */
		void put(CommandNode<CommandSourceStack> command);

		void remove(String name);
	}

	/** @param before the command that had the name before this one, or null */
	private record Taken(CommandNode<CommandSourceStack> command, CommandNode<CommandSourceStack> before) {}

	private final Known known;
	/** The commands of all scripts, from old to new, with what they took. */
	private final Map<CommandTree, Map<String, Taken>> taken = new LinkedHashMap<>();

	CommandNames(Known known) {
		this.known = known;
	}

	void take(CommandTree command) {
		Map<String, Taken> names = new LinkedHashMap<>();
		for (String name : command.names()) {
			for (String label : List.of(name, PREFIX + name)) {
				Taken mine = new Taken(command.node(label), known.get(label));
				known.put(mine.command);
				names.put(label, mine);
			}
		}
		taken.put(command, names);
	}

	void giveBack(CommandTree command) {
		Map<String, Taken> names = taken.remove(command);
		if (names == null) return;
		names.forEach((label, mine) -> {
			if (known.get(label) != mine.command) {
				// Someone took the name after this command. If that's a script, it mustn't bring this command back.
				for (Map<String, Taken> others : taken.values()) {
					others.computeIfPresent(label, (_, other) -> other.before == mine.command ? new Taken(other.command, mine.before) : other);
				}
			} else if (mine.before == null) {
				known.remove(label);
			} else {
				known.put(mine.before);
			}
		});
	}

	/** For when the server started with a new list of commands, and only knows its own and those of plugins. */
	void takeAgain() {
		List<CommandTree> commands = all();
		taken.clear();
		commands.forEach(this::take);
	}

	List<CommandTree> all() {
		return List.copyOf(taken.keySet());
	}

	/**
	 * @param line something that didn't work, like "home ste"
	 * @return what to type, or null when Minecraft's own message says enough
	 */
	Component help(String line, CommandSourceStack source) {
		CommandTree command = find(line.split(" ", 2)[0]);
		return command == null ? null : command.help(line, source);
	}

	/** @return the command that runs when someone types this name, or null when it isn't from a script */
	private CommandTree find(String label) {
		for (Map.Entry<CommandTree, Map<String, Taken>> command : taken.entrySet()) {
			Taken mine = command.getValue().get(label);
			if (mine != null && mine.command == known.get(label)) return command.getKey();
		}
		return null;
	}
}
