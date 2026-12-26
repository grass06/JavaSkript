package dev.scriptjava;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.RenderType;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.scoreboard.Team.Option;
import org.bukkit.scoreboard.Team.OptionStatus;

/**
 * The server's own scoreboard. Its teams say how the names of players look, so a name tag is a team with one player in it.
 * Whoever has a sidebar sees another scoreboard, and that one gets the same teams, and the same numbers next to names.
 */
final class ServerBoard {
	/** The name of a team that's a name tag starts with this. */
	private static final String TAG = "script.java:";
	/** Where numbers can be, apart from the sidebar. */
	private static final List<DisplaySlot> SLOTS = List.of(DisplaySlot.BELOW_NAME, DisplaySlot.PLAYER_LIST);

	/** @param color null for none */
	private record Look(Component before, NamedTextColor color, Component after, Map<Option, OptionStatus> options, boolean showsInvisible,
			Set<String> members) {
		/** How the game makes a new team. */
		static final Look NEW = new Look(Component.empty(), null, Component.empty(),
				Map.of(Option.NAME_TAG_VISIBILITY, OptionStatus.ALWAYS, Option.COLLISION_RULE, OptionStatus.ALWAYS), true, Set.of());

		static Look of(Team team) {
			Map<Option, OptionStatus> options = new EnumMap<>(Option.class);
			for (Option option : NEW.options.keySet()) options.put(option, team.getOption(option));
			return new Look(team.prefix(), team.hasColor() ? NamedTextColor.nearestTo(team.color()) : null, team.suffix(), options,
					team.canSeeFriendlyInvisibles(), Set.copyOf(team.getEntries()));
		}

		static Look of(NameTag tag, String player) {
			Map<Option, OptionStatus> options = new EnumMap<>(NEW.options);
			if (tag.hidden()) options.put(Option.NAME_TAG_VISIBILITY, OptionStatus.NEVER);
			return new Look(tag.before(), tag.color(), tag.after(), options, true, Set.of(player));
		}
	}

	private record Number(int value, NumberFormat format) {}

	/** What's in one of the places, for each player. */
	private record Numbers(Component title, RenderType type, NumberFormat format, Map<String, Number> players) {
		static Numbers of(Objective objective) {
			Map<String, Number> players = new HashMap<>();
			for (Player player : Bukkit.getOnlinePlayers()) {
				Score score = objective.getScoreFor(player);
				if (score.isScoreSet()) players.put(player.getName(), new Number(score.getScore(), score.numberFormat()));
			}
			return new Numbers(objective.displayName(), objective.getRenderType(), objective.numberFormat(), players);
		}

		boolean isLike(Numbers other) {
			return other != null && title.equals(other.title) && type == other.type && Objects.equals(format, other.format);
		}
	}

	private final Scoreboard board = Bukkit.getScoreboardManager().getMainScoreboard();
	private final Set<Scoreboard> copies = new HashSet<>();
	/** What the copies have now. */
	private Map<String, Look> teams = new HashMap<>();
	private Map<DisplaySlot, Numbers> numbers = Map.of();

	/** Tags can be left from before, when the server crashed. */
	ServerBoard() {
		for (Team team : board.getTeams()) if (team.getName().startsWith(TAG)) removeTag(team);
	}

	/** From now on, this one has the same teams and numbers. */
	void copyTo(Scoreboard copy) {
		readAgain();
		copies.add(copy);
		teams.forEach((name, look) -> change(copy, name, null, look));
		numbers.forEach((slot, now) -> change(copy, slot, null, now));
	}

	void forget(Scoreboard copy) {
		copies.remove(copy);
	}

	/** Call this every now and then, because nothing says when a team or a number changes. */
	void update() {
		if (!copies.isEmpty()) readAgain();
	}

	private void readAgain() {
		Map<String, Look> newTeams = new HashMap<>();
		for (Team team : board.getTeams()) newTeams.put(team.getName(), Look.of(team));
		Map<DisplaySlot, Numbers> newNumbers = new EnumMap<>(DisplaySlot.class);
		for (DisplaySlot slot : SLOTS) {
			Objective objective = board.getObjective(slot);
			if (objective != null) newNumbers.put(slot, Numbers.of(objective));
		}
		for (Scoreboard copy : copies) {
			for (String name : teams.keySet()) if (!newTeams.containsKey(name)) change(copy, name, null, null);
			newTeams.forEach((name, look) -> change(copy, name, teams.get(name), look));
			for (DisplaySlot slot : SLOTS) change(copy, slot, numbers.get(slot), newNumbers.get(slot));
		}
		teams = newTeams;
		numbers = newNumbers;
	}

	/** @param tag null for the usual name */
	void showTag(Player player, NameTag tag) {
		String name = TAG + player.getName();
		Team now = board.getTeam(name);
		if (tag == null) {
			if (now != null) removeTag(now);
			update();
			return;
		}
		Team own = board.getEntryTeam(player.getName());
		Look look = Look.of(tag, player.getName());
		change(board, name, now == null ? null : Look.of(now), look);
		if (own != null && !own.getName().equals(name)) {
			// They can't be in two teams, but later they get it back.
			board.getTeam(name).displayName(Component.text(own.getName()));
			update();
			return;
		}
		// To read all teams again would take long when there are many tags.
		for (Scoreboard copy : copies) change(copy, name, teams.get(name), look);
		teams.put(name, look);
	}

	/** Whoever was in another team before is in there again. */
	private void removeTag(Team tag) {
		String before = Script.plain(tag.displayName());
		Set<String> players = tag.getEntries();
		tag.unregister();
		Team own = board.getTeam(before);
		if (own != null && !players.isEmpty()) own.addEntries(players);
	}

	/**
	 * Only does what's different, because everything is sent to the players.
	 *
	 * @param before how the team is now, if it's there
	 * @param now null takes it away
	 */
	private static void change(Scoreboard board, String name, Look before, Look now) {
		if (now != null && now.equals(before)) return;
		Team team = board.getTeam(name);
		if (now == null) {
			if (team != null) team.unregister();
			return;
		}
		if (team == null) team = board.registerNewTeam(name);
		Look old = before == null ? Look.NEW : before;
		if (!now.before.equals(old.before)) team.prefix(now.before);
		if (now.color != old.color) team.color(now.color);
		if (!now.after.equals(old.after)) team.suffix(now.after);
		for (Option option : now.options.keySet()) {
			if (now.options.get(option) != old.options.get(option)) team.setOption(option, now.options.get(option));
		}
		if (now.showsInvisible != old.showsInvisible) team.setCanSeeFriendlyInvisibles(now.showsInvisible);
		for (String member : old.members) if (!now.members.contains(member)) team.removeEntry(member);
		// At the end, so that nobody sees them half done.
		List<String> added = now.members.stream().filter(member -> !old.members.contains(member)).toList();
		if (!added.isEmpty()) team.addEntries(added);
	}

	/** Like the one for teams. */
	private static void change(Scoreboard copy, DisplaySlot slot, Numbers before, Numbers now) {
		if (Objects.equals(before, now)) return;
		Objective objective = copy.getObjective(slot);
		if (objective != null && (now == null || !now.isLike(before))) {
			objective.unregister();
			objective = null;
		}
		if (now == null) return;
		Map<String, Number> old = objective == null ? Map.of() : before.players;
		if (objective == null) {
			objective = copy.registerNewObjective(slot.getId(), Criteria.DUMMY, now.title, now.type);
			objective.numberFormat(now.format);
			objective.setDisplaySlot(slot);
		}
		for (String player : old.keySet()) if (!now.players.containsKey(player)) objective.getScore(player).resetScore();
		for (Map.Entry<String, Number> player : now.players.entrySet()) {
			if (player.getValue().equals(old.get(player.getKey()))) continue;
			Score score = objective.getScore(player.getKey());
			score.setScore(player.getValue().value);
			score.numberFormat(player.getValue().format);
		}
	}
}
