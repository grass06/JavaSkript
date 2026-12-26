package dev.scriptjava;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.entity.Player;

/**
 * Something about players that everyone sees, and that one script changes. When more scripts do that for the same player, the
 * newest counts.
 *
 * @param <T> what it can look like
 */
abstract class Looks<T> {
	/** The scripts that change it, for each player. The newest is the last. */
	private final Map<Player, List<Looks<T>>> scripts;
	private final Map<Player, T> looks = new HashMap<>();

	/** @param scripts the same one for all scripts */
	Looks(Map<Player, List<Looks<T>>> scripts) {
		this.scripts = scripts;
	}

	/** @param look null for how it is without scripts */
	abstract void change(Player player, T look);

	void show(Player player, T look) {
		// A timer can still have someone who left.
		if (!player.isOnline() || look.equals(looks.put(player, look))) return;
		List<Looks<T>> all = scripts.computeIfAbsent(player, _ -> new ArrayList<>());
		if (!all.contains(this)) all.add(this);
		if (all.getLast() == this) change(player, look);
	}

	void reset(Player player) {
		if (looks.remove(player) == null) return;
		List<Looks<T>> all = scripts.get(player);
		boolean isSeen = all.getLast() == this;
		all.remove(this);
		if (all.isEmpty()) scripts.remove(player);
		if (isSeen) change(player, all.isEmpty() ? null : all.getLast().looks.get(player));
	}

	void resetAll() {
		List.copyOf(looks.keySet()).forEach(this::reset);
	}

	/** For someone who leaves, when nobody has to see it any more. */
	void forget(Player player) {
		if (looks.remove(player) != null) scripts.remove(player);
	}
}
