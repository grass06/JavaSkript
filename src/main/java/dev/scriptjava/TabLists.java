package dev.scriptjava;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/** The text of one script above and below the list of players. */
final class TabLists {
	private record Text(String header, String footer) {}

	private final Map<Player, Text> texts = new HashMap<>();

	void show(Player player, String header, String footer) {
		if (!player.isOnline()) return;
		Text text = new Text(header, footer);
		if (!text.equals(texts.put(player, text))) player.sendPlayerListHeaderAndFooter(Script.text(header), Script.text(footer));
	}

	void hide(Player player) {
		if (texts.remove(player) != null) player.sendPlayerListHeaderAndFooter(Component.empty(), Component.empty());
	}

	void hideAll() {
		List.copyOf(texts.keySet()).forEach(this::hide);
	}
}
