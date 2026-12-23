package dev.scriptjava;

import java.time.Duration;
import java.util.UUID;
import org.bukkit.entity.Player;

/** Makes players wait until they can use a command again. The variables have when that is, so a restart doesn't change it. */
final class Cooldown {
	private static final String[] UNITS = {"day", "hour", "minute", "second"};

	private final String command;
	private final long millis;
	private final Platform platform;

	Cooldown(String command, long ticks, Platform platform) {
		this.command = command;
		this.millis = ticks * 50;
		this.platform = platform;
	}

	void check(Player player) throws Refusal {
		long left = left(variable(command, player.getUniqueId()));
		if (left > 0) throw new Refusal("You can use /" + command + " again in " + describe(left) + ".");
	}

	void start(Player player) {
		Script.vars.set(variable(command, player.getUniqueId()), platform.currentMillis() + millis);
	}

	/** Lets this player use the command again right away. */
	static void reset(String command, UUID player) {
		Script.vars.delete(variable(command, player));
	}

	/** Without this, the variables would keep everyone who ever used the command. */
	void forgetOld() {
		String all = variable(command);
		for (String player : Script.vars.keys(all)) {
			if (left(all + "." + player) <= 0) Script.vars.delete(all + "." + player);
		}
	}

	private long left(String variable) {
		return Script.vars.get(variable) instanceof Number end ? end.longValue() - platform.currentMillis() : 0;
	}

	private static String variable(String command, UUID player) {
		return variable(command) + "." + player;
	}

	private static String variable(String command) {
		// A dot would make another level.
		return "cooldowns." + command.replace('.', '_');
	}

	/** 252000 is "4 minutes and 12 seconds". It stops after the second unit, because nobody counts the seconds of a day. */
	static String describe(long millis) {
		Duration time = Duration.ofSeconds(Math.ceilDiv(millis, 1000));
		long[] amounts = {time.toDaysPart(), time.toHoursPart(), time.toMinutesPart(), time.toSecondsPart()};
		int first = 0;
		while (first < UNITS.length - 1 && amounts[first] == 0) first++;
		String text = Plural.of(amounts[first], UNITS[first]);
		int second = first + 1;
		if (second == UNITS.length || amounts[second] == 0) return text;
		return text + " and " + Plural.of(amounts[second], UNITS[second]);
	}
}
