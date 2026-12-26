package dev.scriptjava;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** A player who has to stand still for a while before something happens, like a teleport. */
final class StandStill {
	/** Whoever goes further than this many blocks has moved. */
	private static final double MOST = 1;
	/** Of all scripts, because there's only one place for the text. */
	private static final Map<UUID, StandStill> ALL = new HashMap<>();

	private final ScriptRuntime script;
	private final Player player;
	private final PlayerCallback code;
	/** For when they moved or got hurt. Null for nothing. */
	private final TaskCallback otherwise;
	private final World world;
	private final Vector start;
	private long left;
	private Task timer;

	StandStill(ScriptRuntime script, Player player, long ticks, PlayerCallback code, TaskCallback otherwise) {
		this.script = script;
		this.player = player;
		this.left = ticks;
		this.code = code;
		this.otherwise = otherwise;
		world = player.getWorld();
		start = player.getLocation().toVector();
	}

	/** Takes the place of an older one. */
	void start() {
		if (!script.isRunning()) return;
		if (left <= 0) {
			script.run("standStill", () -> code.run(player));
			return;
		}
		StandStill old = ALL.get(player.getUniqueId());
		if (old != null) old.fail();
		ALL.put(player.getUniqueId(), this);
		timer = script.every("standStill", 1, _ -> look());
		show();
	}

	private void look() throws Exception {
		if (player.getWorld() != world || player.getLocation().toVector().distanceSquared(start) > MOST * MOST) {
			fail();
			player.sendActionBar(Texts.MOVED.with());
			return;
		}
		left--;
		if (left > 0) {
			if (left % 20 == 0) show();
			return;
		}
		end();
		code.run(player);
	}

	private void show() {
		player.sendActionBar(Texts.STAND_STILL.with("time", Script.timeText(left)));
	}

	/** The code for it runs a bit later, because this can be in the middle of an event. */
	private void fail() {
		stop();
		if (otherwise != null) script.later("standStill", 0, otherwise);
	}

	private void stop() {
		ALL.remove(player.getUniqueId());
		timer.cancel();
	}

	/** Without running any code. */
	void end() {
		if (ALL.get(player.getUniqueId()) != this) return;
		stop();
		player.sendActionBar(Component.empty());
	}

	/** Does nothing when they don't wait for this script. */
	static void hurt(Player player, ScriptRuntime script) {
		StandStill hurt = ALL.get(player.getUniqueId());
		if (hurt == null || hurt.script != script) return;
		hurt.fail();
		player.sendActionBar(Texts.HURT.with());
	}

	static void remove(Player gone) {
		StandStill one = ALL.get(gone.getUniqueId());
		if (one != null) one.stop();
	}

	static void endAll(ScriptRuntime script) {
		for (StandStill one : List.copyOf(ALL.values())) if (one.script == script) one.end();
	}
}
