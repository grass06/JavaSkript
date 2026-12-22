package dev.jskript;

/** Code that runs later. It may throw anything: JSkript reports the error with the script's line. */
@FunctionalInterface
public interface TaskCallback {
	void run() throws Exception;
}
