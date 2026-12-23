package dev.scriptjava;

/** Code that runs a number of times. */
@FunctionalInterface
public interface RepeatCallback {
	/** @param i how many times it ran before: 0 the first time */
	void run(int i) throws Exception;
}
