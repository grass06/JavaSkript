package dev.scriptjava;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/** The boss bars of one script: one for each player. */
final class BossBars {
	private final Map<Player, BossBar> bars = new HashMap<>();

	/** @param progress how full it is, from 0 to 1 */
	void show(Player player, Component text, double progress, BossBar.Color color) {
		// A timer can still have someone who left.
		if (!player.isOnline()) return;
		// 0 / 0 is no number at all.
		float full = Double.isNaN(progress) ? 0 : Math.clamp((float) progress, 0, 1);
		BossBar bar = bars.get(player);
		if (bar == null) {
			bar = BossBar.bossBar(text, full, color, BossBar.Overlay.PROGRESS);
			bars.put(player, bar);
			player.showBossBar(bar);
		} else {
			// It would send the same text again.
			if (!bar.name().equals(text)) bar.name(text);
			bar.progress(full).color(color);
		}
	}

	void hide(Player player) {
		BossBar bar = bars.remove(player);
		if (bar != null) player.hideBossBar(bar);
	}

	void hideAll() {
		List.copyOf(bars.keySet()).forEach(this::hide);
	}
}
