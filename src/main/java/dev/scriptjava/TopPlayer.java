package dev.scriptjava;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Someone in a list of {@link Variables#top}.
 *
 * @param place 1 for the highest number
 */
public record TopPlayer(int place, UUID id, Number value) {
	/** Looking up the name of someone who's offline reads a file, and lists are often shown again and again. */
	private static final Map<UUID, String> NAMES = new ConcurrentHashMap<>();

	/** The player's name, also when they aren't online. */
	public String name() {
		Player online = Bukkit.getPlayer(id);
		String name = online == null ? NAMES.get(id) : online.getName();
		if (name == null) name = Bukkit.getOfflinePlayer(id).getName();
		if (name == null) return "Unknown";
		NAMES.put(id, name);
		return name;
	}
}
