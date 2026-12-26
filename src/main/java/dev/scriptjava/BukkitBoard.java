package dev.scriptjava;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import java.util.HashSet;
import java.util.Set;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;

/**
 * A sidebar needs a scoreboard, and a player only sees one at a time. On the server's own one everyone would see the
 * same, so each sidebar gets another one. When there's more than one for a player, the newest is on top.
 */
final class BukkitBoard implements Board {
	/** The ones that are there now, from all scripts. */
	private static final Set<BukkitBoard> BOARDS = new HashSet<>();

	private final Player player;
	private final ServerBoard server;
	private final Scoreboard scoreboard = Bukkit.getScoreboardManager().getNewScoreboard();
	private final Objective objective = scoreboard.registerNewObjective("sidebar", Criteria.DUMMY, Component.empty());
	/** What's below it. Null while the player hasn't seen it yet. */
	private Scoreboard below;

	BukkitBoard(Player player, ServerBoard server) {
		this.player = player;
		this.server = server;
		objective.setDisplaySlot(DisplaySlot.SIDEBAR);
		objective.numberFormat(NumberFormat.blank());
	}

	@Override
	public void title(Component title) {
		objective.displayName(title);
	}

	@Override
	public void line(int line, Component text) {
		Score score = objective.getScore("line" + line);
		if (text == null) {
			score.resetScore();
			return;
		}
		// The highest number is at the top.
		score.setScore(-line);
		score.customName(text);
	}

	@Override
	public void show() {
		Scoreboard now = player.getScoreboard();
		if (below == null) {
			below = now;
			BOARDS.add(this);
			server.copyTo(scoreboard);
			player.setScoreboard(scoreboard);
		} else if (now.equals(Bukkit.getScoreboardManager().getMainScoreboard())) {
			// Another plugin was in its place, and it's done.
			player.setScoreboard(scoreboard);
		}
	}

	@Override
	public void remove() {
		BOARDS.remove(this);
		server.forget(scoreboard);
		for (BukkitBoard other : BOARDS) if (scoreboard.equals(other.below)) other.below = below;
		if (below != null && player.getScoreboard().equals(scoreboard)) player.setScoreboard(below);
	}
}
