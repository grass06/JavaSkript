package dev.scriptjava;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/** How much of the server's time a script takes: in the last full minute, or since it's there when that's shorter. */
final class Usage {
	/**
	 * @param where like "/shop" or "PlayerMoveEvent"
	 * @param share from 0 for nothing to 1 for all the time there is
	 */
	record Use(String where, double share, long times) {}

	private static final class Sum {
		private long nanos;
		private long times;
	}

	private static final long MINUTE = 60_000_000_000L;

	/** What the code inside of the one that runs now took, also when it's from another script. Only the main thread uses it. */
	private static long inside;
	/** How much code of scripts runs now, one inside of the other. */
	private static int depth;

	private final LongSupplier clock;
	private Map<String, Sum> now = new HashMap<>();
	private long start;
	/** Null in the first minute. */
	private Map<String, Sum> before;

	/** @param clock in nanoseconds */
	Usage(LongSupplier clock) {
		this.clock = clock;
		this.start = clock.getAsLong();
	}

	/** Whether the code that runs now is there because of other code of a script, for example when that caused an event. */
	static boolean isInsideOther() {
		return depth > 1;
	}

	/** Runs code of the main thread and adds how long it took. */
	void measure(String where, Runnable code) {
		long around = inside;
		inside = 0;
		depth++;
		long from = clock.getAsLong();
		try {
			code.run();
		} finally {
			long to = clock.getAsLong();
			look(to);
			Sum sum = now.computeIfAbsent(where, _ -> new Sum());
			sum.nanos += to - from - inside;
			sum.times++;
			inside = around + to - from;
			depth--;
		}
	}

	/** Starts a new minute when this one is over. */
	private void look(long time) {
		long minutes = (time - start) / MINUTE;
		if (minutes == 0) return;
		before = minutes == 1 ? now : Map.of();
		now = new HashMap<>();
		start += minutes * MINUTE;
	}

	/** What took the most time first. */
	List<Use> uses() {
		long time = clock.getAsLong();
		look(time);
		double all = before == null ? Math.max(1, time - start) : MINUTE;
		return (before == null ? now : before).entrySet().stream()
				.map(use -> new Use(use.getKey(), use.getValue().nanos / all, use.getValue().times))
				.sorted(Comparator.comparingDouble(Use::share).reversed().thenComparing(Use::where)).toList();
	}

	/** Of everything together. */
	double share() {
		return uses().stream().mapToDouble(Use::share).sum();
	}
}
