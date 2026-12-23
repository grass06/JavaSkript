package dev.scriptjava;

/** Code that runs a number of times, and can stop earlier with {@code timer.cancel()}. */
@FunctionalInterface
public interface RepeatTimerCallback {
	/** @param i how many times it ran before: 0 the first time */
	void run(int i, Task timer) throws Exception;
}
