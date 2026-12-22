package dev.jskript;

/** A delayed or repeating task of a script. */
public interface Task {
	void cancel();

	boolean isCancelled();
}
