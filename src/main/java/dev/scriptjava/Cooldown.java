package dev.scriptjava;

import java.time.Duration;
import java.util.UUID;
import java.util.function.LongSupplier;
import org.bukkit.entity.Player;

/** Makes players wait until they can do something again. The variables have when that is, so a restart doesn't change it. */
final class Cooldown {
	private static final String ALL = "cooldowns";
	private static final Texts[] ONE = {Texts.DAY, Texts.HOUR, Texts.MINUTE, Texts.SECOND};
	private static final Texts[] MORE = {Texts.DAYS, Texts.HOURS, Texts.MINUTES, Texts.SECONDS};

	/** The time of day, because it also counts while the server is off. */
	static LongSupplier clock = System::currentTimeMillis;

	private final String name;
	private final long millis;

	/** @param name a command, or any other name */
	Cooldown(String name, long ticks) {
		this.name = name;
		this.millis = ticks * 50;
	}

	/** For the command with this name. */
	void check(Player player) throws Refusal {
		long left = left(name, player.getUniqueId());
		if (left > 0) throw new Refusal(Texts.COOLDOWN.with("command", "/" + name, "time", describe(left)));
	}

	void start(UUID player) {
		Script.vars.set(variable(name, player), clock.getAsLong() + millis);
	}

	/** @return whether this player still has to wait. When not, the time starts now */
	boolean startOrWait(UUID player) {
		if (left(name, player) > 0) return true;
		start(player);
		return false;
	}

	/** Lets this player do it again right away. */
	static void reset(String name, UUID player) {
		Script.vars.delete(variable(name, player));
	}

	/** In milliseconds, 0 when this player doesn't have to wait. */
	static long left(String name, UUID player) {
		return left(variable(name, player));
	}

	/** Without this, the variables would keep everyone who ever did something with a cooldown. */
	static void forgetOld() {
		for (String name : Script.vars.keys(ALL)) {
			for (String player : Script.vars.keys(ALL + "." + name)) {
				String variable = ALL + "." + name + "." + player;
				// Nobody can start it again in between.
				synchronized (Script.vars) {
					if (left(variable) == 0) Script.vars.delete(variable);
				}
			}
		}
	}

	private static long left(String variable) {
		return Script.vars.get(variable) instanceof Number end ? Math.max(0, end.longValue() - clock.getAsLong()) : 0;
	}

	private static String variable(String name, UUID player) {
		// A dot would make another level.
		return ALL + "." + name.replace('.', '_') + "." + player;
	}

	/** 252000 is "4 minutes and 12 seconds". It stops after the second unit, because nobody counts the seconds of a day. */
	static String describe(long millis) {
		Duration time = Duration.ofSeconds(Math.ceilDiv(millis, 1000));
		long[] amounts = {time.toDaysPart(), time.toHoursPart(), time.toMinutesPart(), time.toSecondsPart()};
		int first = 0;
		while (first < amounts.length - 1 && amounts[first] == 0) first++;
		String text = describe(amounts[first], first);
		int second = first + 1;
		if (second == amounts.length || amounts[second] == 0) return text;
		return text + " " + Texts.AND.word() + " " + describe(amounts[second], second);
	}

	private static String describe(long amount, int unit) {
		return amount + " " + (amount == 1 ? ONE : MORE)[unit].word();
	}
}
