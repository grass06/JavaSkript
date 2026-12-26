package dev.scriptjava;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.entity.Player;

/** What one script allows players, or doesn't let them do. */
final class Permissions {
	/** @param takeBack undoes it */
	private record Given(Map<String, Boolean> names, Runnable takeBack) {}

	private final Platform platform;
	private final Map<Player, Given> given = new HashMap<>();

	Permissions(Platform platform) {
		this.platform = platform;
	}

	/** @param names all of them. The ones from before that aren't there anymore are taken back */
	void set(Player player, Collection<String> names) {
		Map<String, Boolean> all = new HashMap<>();
		for (String name : names) {
			boolean allowed = !name.startsWith("-");
			String permission = allowed ? name : name.substring(1);
			if (!permission.matches("[^\\s,]+")) {
				throw new IllegalArgumentException("\"" + name + "\" can't be a permission. They look like my.fly, or -my.fly to take one away.");
			}
			all.put(permission.toLowerCase(Locale.ROOT), allowed);
		}
		Given before = given.get(player);
		// A timer can still have someone who left.
		if (!player.isOnline() || all.equals(before == null ? Map.of() : before.names())) return;
		takeBack(player);
		if (!all.isEmpty()) given.put(player, new Given(all, platform.givePermissions(player, all)));
	}

	private void takeBack(Player player) {
		Given before = given.remove(player);
		if (before != null) before.takeBack().run();
	}

	/** For someone who leaves. The server doesn't keep them, and until then other code can still look what they have. */
	void forget(Player player) {
		given.remove(player);
	}

	void takeAllBack() {
		List.copyOf(given.keySet()).forEach(this::takeBack);
	}
}
