package dev.scriptjava;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.command.Command;

/** Gives the commands of scripts their names, and gives the names back to who had them when the script is gone. */
final class CommandNames {
	private static final String PREFIX = "script.java:";

	private final Map<String, Command> known;
	/** For every command of a script: the command that had each of its names before it, or null. */
	private final Map<Command, Map<String, Command>> before = new IdentityHashMap<>();

	/** @param known the server's commands by name */
	CommandNames(Map<String, Command> known) {
		this.known = known;
	}

	void take(Command command) {
		List<String> names = new ArrayList<>(command.getAliases());
		names.add(command.getName());
		Map<String, Command> previous = new HashMap<>();
		for (String name : names) {
			for (String label : List.of(name, PREFIX + name)) {
				Command owner = known.get(label);
				if (owner == command) continue;
				previous.put(label, owner);
				known.put(label, command);
			}
		}
		before.put(command, previous);
	}

	void giveBack(Command command) {
		Map<String, Command> previous = before.remove(command);
		if (previous == null) return;
		previous.forEach((label, owner) -> {
			if (known.get(label) != command) {
				// Someone took the name after this command. If that's a script, it mustn't bring this command back.
				before.values().forEach(others -> others.replace(label, command, owner));
			} else if (owner == null) {
				known.remove(label);
			} else {
				known.put(label, owner);
			}
		});
	}
}
