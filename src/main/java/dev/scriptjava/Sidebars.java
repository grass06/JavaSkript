package dev.scriptjava;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.bukkit.entity.Player;

/** The sidebars of one script. It knows what's on them, so that only what's different has to be sent. */
final class Sidebars {
	/** The game doesn't show more. */
	private static final int MAX_LINES = 15;

	private static final class Sidebar {
		final Board board;
		String title;
		List<String> lines = List.of();

		Sidebar(Board board) {
			this.board = board;
		}
	}

	private final Platform platform;
	private final Map<Player, Sidebar> sidebars = new HashMap<>();

	Sidebars(Platform platform) {
		this.platform = platform;
	}

	void show(Player player, String title, List<String> lines) {
		if (lines.size() > MAX_LINES) {
			throw new IllegalArgumentException("A sidebar can have up to " + MAX_LINES + " lines, not " + lines.size() + ".");
		}
		// A timer can still have someone who left.
		if (!player.isOnline()) return;
		Sidebar sidebar = sidebars.computeIfAbsent(player, _ -> new Sidebar(platform.createBoard(player)));
		if (!title.equals(sidebar.title)) sidebar.board.title(Script.text(title));
		for (int line = 0; line < MAX_LINES; line++) {
			String text = line(lines, line);
			if (!Objects.equals(text, line(sidebar.lines, line))) sidebar.board.line(line, text == null ? null : Script.text(text));
		}
		sidebar.title = title;
		sidebar.lines = List.copyOf(lines);
		sidebar.board.show();
	}

	/** @return null when there aren't that many */
	private static String line(List<String> lines, int line) {
		return line < lines.size() ? lines.get(line) : null;
	}

	void hide(Player player) {
		Sidebar sidebar = sidebars.remove(player);
		if (sidebar != null) sidebar.board.remove();
	}

	void hideAll() {
		List.copyOf(sidebars.keySet()).forEach(this::hide);
	}
}
