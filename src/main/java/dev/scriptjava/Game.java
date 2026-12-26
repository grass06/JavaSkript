package dev.scriptjava;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.audience.ForwardingAudience;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * A game with rounds that players join. When enough of them are there, it counts down and starts. Then everything they had is
 * put away, and they get it back when they're out or when the game is over. The last one in the game wins.
 *
 * <p>It also stands for everyone in it, so {@code send(game, "<red>Hurry up!")} tells them all.
 */
public final class Game implements ForwardingAudience {
	private static final long USUAL_COUNTDOWN = 10 * 20;
	/** The last ones of the countdown make a sound. */
	private static final long LAST_TICKS = 3 * 20;

	/** Who's in a game now, also those who only watch. Of all scripts, because nobody can be in two. */
	private static final Map<Player, Game> GAMES = new HashMap<>();

	private enum State { WAITING, RUNNING, ENDING }

	private final ScriptRuntime script;
	private final String name;
	private final int least;
	private final int most;
	private long countdown = USUAL_COUNTDOWN;
	private Location lobby;
	private Location watching;
	private List<String> teams = List.of();
	private TaskCallback onStart = () -> {};
	private PlayerCallback onOut = _ -> {};
	private PlayerCallback onRespawn;
	private PlayerCallback onWin;
	private TextCallback onTeamWin = _ -> {};
	private TaskCallback onEnd = () -> {};

	private State state = State.WAITING;
	private final Set<Player> players = new LinkedHashSet<>();
	private final Set<Player> watchers = new LinkedHashSet<>();
	/** Only from the start to the end. It still has those who are out. */
	private final Map<Player, String> teamOf = new HashMap<>();
	/** How many could win when it started: players, or teams. */
	private int sidesAtStart;
	/** Null when it doesn't count down. */
	private Task timer;
	private int round;
	/** The code of the start, which can still wait in the middle. Null when there's none. */
	private Task story;

	Game(ScriptRuntime script, String name, int least, int most) {
		if (name.isBlank()) throw new IllegalArgumentException("A game needs a name.");
		if (least < 1) throw new IllegalArgumentException("A game needs at least 1 player, not " + least + ".");
		if (most < least) throw new IllegalArgumentException("There's no room for " + least + " players in a game with " + most + " at most.");
		this.script = script;
		this.name = name;
		this.least = least;
		this.most = most;
	}

	/** How long it counts down when enough players are there. Without this it's 10 seconds: {@code game.countdown(seconds(30))}. */
	public Game countdown(long ticks) {
		if (ticks < 0) throw new IllegalArgumentException("The time can't be " + ticks + ".");
		countdown = ticks;
		return this;
	}

	/** Players wait here until it starts, and their things are put away from then on. Without this they stay where they are. */
	public Game lobby(Location place) {
		lobby = place.clone();
		return this;
	}

	/** Those who are out can fly around and watch until it's over. They begin here. Without this they go back at once. */
	public Game watchFrom(Location place) {
		watching = place.clone();
		return this;
	}

	/**
	 * Splits the players into teams each time it starts: {@code game.teams("Red", "Blue")}. The ones of a team can't hurt each
	 * other, and the last team in the game wins. {@link #team} says who's in one.
	 */
	public Game teams(String... names) {
		if (names.length < 2 || new HashSet<>(List.of(names)).size() < names.length) {
			throw new IllegalArgumentException("Two teams or more need different names.");
		}
		teams = List.of(names);
		return this;
	}

	/**
	 * Runs when it starts: bring the players to their places and give them what they need. They have nothing then. The code can
	 * wait with {@code pause}, and stops when the game is over.
	 */
	public Game onStart(TaskCallback code) {
		onStart = code;
		return this;
	}

	/** Runs when someone lost or left: {@code game.onOut(player -> send(game, player.getName() + " is out"))}. */
	public Game onOut(PlayerCallback code) {
		onOut = code;
		return this;
	}

	/** With this, who dies stays in the game. The code runs when they're back, to bring them to their place again. */
	public Game onRespawn(PlayerCallback code) {
		onRespawn = code;
		return this;
	}

	/**
	 * Runs when someone won. The items, levels and effects that players get here stay with them. The code can wait with
	 * {@code pause}, for example so that they can celebrate, and after it everyone gets their things back.
	 */
	public Game onWin(PlayerCallback code) {
		onWin = code;
		return this;
	}

	/** Like {@link #onWin}, for a game with teams. The code gets the name of the team. */
	public Game onTeamWin(TextCallback code) {
		onTeamWin = code;
		return this;
	}

	/** Runs at the end of each game, also when nobody won or when the server stops. A good place to clean up. */
	public Game onEnd(TaskCallback code) {
		onEnd = code;
		return this;
	}

	/**
	 * Lets a player in. When that doesn't work, because it's full for example, they read why.
	 *
	 * @return whether they're in now
	 */
	public boolean join(Player player) {
		Game other = GAMES.get(player);
		if (other != null) return refuse(player, Texts.ALREADY_IN, other);
		if (state != State.WAITING) return refuse(player, Texts.RUNNING, this);
		if (players.size() >= most) return refuse(player, Texts.FULL, this);
		if (!script.isRunning() || !player.isOnline() || player.isDead()) return false;
		GAMES.put(player, this);
		players.add(player);
		if (lobby != null) {
			script.putAway(player);
			player.teleport(lobby);
		}
		tell(Texts.JOINED, player);
		if (players.size() >= least && timer == null) countDown();
		return true;
	}

	private static boolean refuse(Player player, Texts why, Game game) {
		player.sendMessage(why.with("game", game.name));
		return false;
	}

	/**
	 * Takes a player out who doesn't want to play or watch any more. They get their things back.
	 *
	 * @return false when they aren't in this game
	 */
	public boolean leave(Player player) {
		if (GAMES.get(player) != this) return false;
		if (state == State.RUNNING && players.contains(player)) {
			lose(player, false);
			return true;
		}
		remove(player);
		if (state == State.WAITING) {
			tell(Texts.LEFT, player);
			if (timer != null && players.size() < least) {
				stopCountdown();
				sendMessage(Texts.TOO_FEW.with("game", name));
			}
		}
		return true;
	}

	/** Says that a player lost. It does nothing when they aren't in the game. */
	public void out(Player player) {
		if (state == State.RUNNING && players.contains(player)) lose(player, watching != null);
	}

	/** Lets a player win, or their team, and the game is over. It does nothing when they aren't in the game. */
	public void win(Player player) {
		if (state == State.RUNNING && players.contains(player)) finish(player);
	}

	/** Starts it now, without waiting for more players. */
	public void start() {
		if (state != State.WAITING || players.isEmpty()) return;
		stopCountdown();
		if (!teams.isEmpty() && onWin != null) {
			throw new IllegalStateException(name + " has teams, so use onTeamWin(team -> ...) instead of onWin.");
		}
		state = State.RUNNING;
		int thisRound = ++round;
		for (Player player : players()) {
			if (player.isDead()) player.spigot().respawn();
			script.putAway(player);
		}
		makeTeams();
		sidesAtStart = sides();
		Task code = script.steps(null, () -> {
			try {
				onStart.run();
			} catch (Exception e) {
				// Without what it does, nobody could play.
				if (round == thisRound) end();
				throw e;
			}
		});
		// It can be over already.
		if (state == State.RUNNING && round == thisRound) story = code;
		else code.cancel();
	}

	/** Ends it now. Nobody wins, and everyone gets their things back. */
	public void end() {
		if (state == State.RUNNING) finish(null);
		if (state != State.WAITING) return;
		stopCountdown();
		players().forEach(this::remove);
	}

	/** Everyone who's still in the game, or who waits for the start. */
	public List<Player> players() {
		return List.copyOf(players);
	}

	/** Whether a player is still in the game, or waits for the start. */
	public boolean has(Player player) {
		return players.contains(player);
	}

	/** Whether it started and isn't over. */
	public boolean isRunning() {
		return state == State.RUNNING;
	}

	/** Those of a team who are still in the game: {@code for (Player player : game.team("Red")) player.teleport(redBase)}. */
	public List<Player> team(String name) {
		if (!teams.contains(name)) {
			throw new IllegalArgumentException("'" + name + "' isn't a team of " + this.name + ". Its teams are "
					+ (teams.isEmpty() ? "missing, see teams(...)" : String.join(" and ", teams)) + ".");
		}
		return players.stream().filter(player -> name.equals(teamOf.get(player))).toList();
	}

	/** The team of a player, also when they're out. Null before the start, and for everyone else. */
	public String teamOf(Player player) {
		return teamOf.get(player);
	}

	/** Everyone in it and those who watch. That's how {@code send(game, ...)} works. */
	@Override
	public Iterable<? extends Audience> audiences() {
		return everyone();
	}

	private List<Player> everyone() {
		return Stream.concat(players.stream(), watchers.stream()).toList();
	}

	@Override
	public String toString() {
		return name;
	}

	private void countDown() {
		long[] left = {countdown};
		showCountdown(left[0]);
		timer = script.every("game", 1, _ -> {
			left[0]--;
			if (left[0] <= 0) start();
			else if (left[0] % 20 == 0) showCountdown(left[0]);
		});
	}

	private void showCountdown(long left) {
		if (left == 0) return;
		sendActionBar(Texts.STARTS_IN.with("game", name, "time", Script.timeText(left)));
		if (left <= LAST_TICKS) Script.sound(this, Sound.BLOCK_NOTE_BLOCK_HAT);
	}

	private void stopCountdown() {
		if (timer != null) timer.cancel();
		timer = null;
	}

	private void makeTeams() {
		if (teams.isEmpty()) return;
		List<Player> mixed = new ArrayList<>(players);
		Collections.shuffle(mixed);
		for (int i = 0; i < mixed.size(); i++) teamOf.put(mixed.get(i), teams.get(i % teams.size()));
	}

	/** How many players or teams can still win. */
	private int sides() {
		return teams.isEmpty() ? players.size() : (int) players.stream().map(teamOf::get).distinct().count();
	}

	private void lose(Player player, boolean canWatch) {
		players.remove(player);
		script.run("game", () -> onOut.run(player));
		// The code can do something with them itself.
		if (GAMES.get(player) == this) {
			if (canWatch) {
				watchers.add(player);
				// The dead start to watch when they're back.
				if (!player.isDead()) watch(player);
			} else {
				remove(player);
			}
		}
		// Who plays alone can only lose.
		if (state == State.RUNNING && sides() <= (sidesAtStart > 1 ? 1 : 0)) finish(players.isEmpty() ? null : players.iterator().next());
	}

	private void watch(Player player) {
		script.putAway(player);
		player.teleport(watching);
		player.setGameMode(GameMode.SPECTATOR);
	}

	/** @param winner null when there's none */
	private void finish(Player winner) {
		state = State.ENDING;
		if (story != null) story.cancel();
		story = null;
		// The dead have nothing yet. See isBack().
		for (Player player : everyone()) if (!player.isDead()) script.platform().clearForPrizes(player);
		script.steps(null, () -> {
			try {
				if (winner != null && teams.isEmpty() && onWin != null) onWin.run(winner);
				if (winner != null && !teams.isEmpty()) onTeamWin.run(teamOf.get(winner));
			} finally {
				try {
					onEnd.run();
				} finally {
					isOver();
				}
			}
		});
	}

	private void isOver() {
		everyone().forEach(this::remove);
		teamOf.clear();
		state = State.WAITING;
	}

	private void remove(Player player) {
		GAMES.remove(player);
		players.remove(player);
		watchers.remove(player);
		script.run("game", () -> script.giveBack(player));
	}

	private void tell(Texts what, Player about) {
		sendMessage(what.with("player", about.getName(), "game", name, "count", String.valueOf(players.size()), "most", String.valueOf(most)));
	}

	void died(Player player) {
		if (onRespawn == null) out(player);
	}

	void isBack(Player player) {
		if (GAMES.get(player) != this) return;
		if (watchers.contains(player)) watch(player);
		else if (onRespawn != null && state == State.RUNNING) script.run("game", () -> onRespawn.run(player));
		if (state == State.ENDING) script.platform().clearForPrizes(player);
	}

	/** Whether someone is still in the game, but nothing counts any more. */
	boolean isOverFor(Player player) {
		return state == State.ENDING && players.contains(player);
	}

	/**
	 * The ones of a team can't hurt each other, and at the end nobody gets hurt.
	 *
	 * @param attacker null when it's nobody
	 */
	boolean canHurt(Entity attacker, Player victim) {
		if (isOverFor(victim)) return false;
		return !(attacker instanceof Player other) || other.equals(victim) || !players.contains(other) || !players.contains(victim)
				|| teamOf.get(victim) == null || !teamOf.get(victim).equals(teamOf.get(other));
	}

	/** For the end of the script. The rest is done by {@link #end}, except when the code for the end still waits. */
	void forgetAll() {
		GAMES.values().removeIf(game -> game == this);
	}
}
