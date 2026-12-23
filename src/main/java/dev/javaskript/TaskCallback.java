package dev.javaskript;

/** Code that runs later. It may throw anything: JavaSkript reports the error with the script's line. */
@FunctionalInterface
public interface TaskCallback {
	void run() throws Exception;
}
