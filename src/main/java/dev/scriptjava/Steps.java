package dev.scriptjava;

import java.util.concurrent.Semaphore;
import java.util.function.BooleanSupplier;
import org.bukkit.entity.Player;

/**
 * Code that can wait in the middle. It has a thread of its own, but never runs at the same time as the main thread: that one
 * waits until the code pauses or ends. So the code can do all that other code of a script can.
 */
final class Steps implements Task {
	/** So many threads can wait at the same time, of all scripts together. */
	static final int MOST = 500;
	/** How often it looks if a player who has to answer something is still there. */
	private static final long LOOK_TICKS = 100;
	private static final int SPINS = 1000;

	/** Stops the code. It isn't an exception, so that the code doesn't catch it. What's in "finally" still runs. */
	private static final class Stopped extends Error {
		Stopped() {
			super(null, null, false, false);
		}
	}

	/** The one whose code runs on this thread. */
	private static final ThreadLocal<Steps> CURRENT = new ThreadLocal<>();
	private static int waiting;

	private final ScriptRuntime script;
	/** It stops when they leave. Null when it's not about a player. */
	private final Player player;
	private final TaskCallback code;
	private final Semaphore codeMayRun = new Semaphore(0);
	private final Semaphore mainMayRun = new Semaphore(0);
	private Task alarm;
	private boolean paused;
	private volatile boolean cancelled;

	Steps(ScriptRuntime script, Player player, TaskCallback code) {
		this.script = script;
		this.player = player;
		this.code = code;
	}

	/** @param what for the error when this isn't in the middle of steps, like "pause" */
	static Steps current(String what, String instead) {
		Steps steps = CURRENT.get();
		if (steps == null) throw new IllegalStateException(what + " only works in steps(() -> { ... })." + instead);
		return steps;
	}

	/**
	 * Says whose code runs on this thread now.
	 *
	 * @param steps null for other code of a script, like for an event. That can't pause, also when steps caused the event
	 * @return whose code it was before
	 */
	static Steps enter(Steps steps) {
		Steps before = CURRENT.get();
		if (before != steps) CURRENT.set(steps);
		return before;
	}

	/** Runs the code until it pauses or ends. Only call this on the main thread, like all the others without a comment. */
	void start() {
		if (cancelled) return;
		script.platform().runBeside(() -> {
			try {
				script.runUnmeasured("steps", this::runCode);
			} finally {
				script.ended(this);
				mainMayRun.release();
			}
		});
		waitForCode();
	}

	private void waitForCode() {
		script.usage().measure("steps", this::waitNow);
	}

	private void waitNow() {
		// Most of the time it's done sooner than a thread falls asleep and wakes up again.
		for (int i = 0; i < SPINS; i++) {
			if (mainMayRun.tryAcquire()) return;
			Thread.onSpinWait();
		}
		mainMayRun.acquireUninterruptibly();
	}

	private void runCode() throws Exception {
		if (!script.platform().isMainThread()) {
			throw new IllegalStateException("steps doesn't work with this version of Paper. Use later(...) instead.");
		}
		enter(this);
		try {
			stopWhenGone();
			code.run();
		} catch (Stopped _) {
			// That's what it's for.
		}
	}

	private void stopWhenGone() {
		if (cancelled || player != null && !player.isConnected()) throw new Stopped();
	}

	/** Only its own code can call this. {@link #goOn} ends it earlier. */
	void pause(long ticks) {
		stopWhenGone();
		if (waiting >= MOST) {
			throw new IllegalStateException(MOST + " steps are waiting already, and that's the most. For something that happens this"
					+ " often, use later(...).");
		}
		alarm = script.platform().runLater(Math.max(1, ticks), this::goOn);
		waiting++;
		paused = true;
		mainMayRun.release();
		codeMayRun.acquireUninterruptibly();
		stopWhenGone();
	}

	/** Only its own code can call this. Without an answer the code stops here. */
	void waitForAnswer(Player from, long most, BooleanSupplier isThere) {
		for (long left = most; !isThere.getAsBoolean(); left -= LOOK_TICKS) {
			if (left <= 0 || !from.isConnected()) throw new Stopped();
			pause(Math.min(left, LOOK_TICKS));
		}
	}

	/** Only its own code can call this. {@link #goOn} says when it's there. */
	void waitFor(BooleanSupplier isThere) {
		while (!isThere.getAsBoolean()) pause(LOOK_TICKS);
	}

	void goOn() {
		if (!paused) return;
		paused = false;
		waiting--;
		alarm.cancel();
		codeMayRun.release();
		waitForCode();
	}

	void playerLeft(Player gone) {
		if (gone == player) cancel();
	}

	/** Can be called on every thread. When the code runs right now, it stops when it wants to pause. */
	@Override
	public void cancel() {
		cancelled = true;
		if (script.platform().isMainThread()) goOn();
		else script.platform().runSync(this::goOn);
	}

	@Override
	public boolean isCancelled() {
		return cancelled;
	}
}
