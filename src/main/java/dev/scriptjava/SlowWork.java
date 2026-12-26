package dev.scriptjava;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.Queue;
import java.util.concurrent.TimeUnit;

/** Does things that are too much for one tick in several ones, so that the server doesn't stop for them. */
final class SlowWork {
	/** A tick has 50 ms for everything. */
	private static final long MOST = TimeUnit.MILLISECONDS.toNanos(10);

	private final ScriptRuntime script;
	private final String where;
	/** One after the other, so that the last one counts. */
	private final Queue<Iterator<Runnable>> things = new ArrayDeque<>();
	private Task timer;

	/** @param where what it is, for errors */
	SlowWork(ScriptRuntime script, String where) {
		this.script = script;
		this.where = where;
	}

	/** Starts right away. When it isn't much, it's done when this returns. */
	void add(Iterator<Runnable> parts) {
		things.add(parts);
		if (timer != null || goOn()) return;
		timer = script.every(where, 1, task -> {
			if (!goOn()) return;
			task.cancel();
			timer = null;
		});
	}

	/** @return whether everything is done */
	private boolean goOn() {
		long end = System.nanoTime() + MOST;
		for (; !things.isEmpty(); things.remove()) {
			Iterator<Runnable> parts = things.peek();
			while (parts.hasNext()) {
				if (System.nanoTime() > end) return false;
				try {
					parts.next().run();
				} catch (RuntimeException e) {
					things.remove();
					throw e;
				}
			}
		}
		return true;
	}
}
