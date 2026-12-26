package dev.scriptjava;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Whose things a script has put away. They're in the player's own data, which the server saves together with what they have
 * now. So a crash can't lose them, and nobody has them twice.
 */
final class PutAway {
	/** Who has the things of a player. Nobody after they got them back, or when that only has to wait until they're alive. */
	private static final Map<Player, PutAway> SCRIPTS = new HashMap<>();

	private final Platform platform;

	PutAway(ScriptRuntime script) {
		platform = script.platform();
		script.onQuit(player -> {
			if (SCRIPTS.get(player) == this) giveBack(platform, player);
		});
	}

	void putAway(Player player) {
		if (!player.isOnline()) return;
		if (player.isDead()) throw new IllegalStateException(player.getName() + " is dead, so there's nothing to put away.");
		SCRIPTS.putIfAbsent(player, this);
		// What a game gave them meanwhile isn't worth keeping.
		if (!platform.hasPutAway(player)) platform.putAway(player);
		platform.clearThings(player);
	}

	/**
	 * It doesn't matter which script put the things away.
	 *
	 * @return whether there's something to give back
	 */
	static boolean giveBack(Platform platform, Player player) {
		SCRIPTS.remove(player);
		boolean isThere = platform.hasPutAway(player);
		// Their inventory gets empty when they respawn.
		if (isThere && !player.isDead()) platform.giveBack(player);
		return isThere;
	}

	/** When something goes wrong with one player, the others still get theirs. */
	void giveBackAll() {
		RuntimeException error = null;
		for (Player player : List.copyOf(SCRIPTS.keySet())) {
			if (SCRIPTS.get(player) != this) continue;
			try {
				giveBack(platform, player);
			} catch (RuntimeException e) {
				error = e;
			}
		}
		if (error != null) throw error;
	}

	/** Gives things back that no script has any more, because the server crashed or the player was dead. */
	static final class Returning implements Listener {
		private final Platform platform;

		Returning(Platform platform) {
			this.platform = platform;
		}

		/** Before scripts see them. */
		@EventHandler(priority = EventPriority.LOWEST)
		public void onJoin(PlayerJoinEvent event) {
			giveBack(event.getPlayer());
		}

		@EventHandler(priority = EventPriority.LOWEST)
		public void onRespawn(PlayerPostRespawnEvent event) {
			giveBack(event.getPlayer());
		}

		private void giveBack(Player player) {
			if (!SCRIPTS.containsKey(player) && !player.isDead() && platform.hasPutAway(player)) platform.giveBack(player);
		}
	}
}
