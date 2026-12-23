package dev.scriptjava;

/** Code that runs later. It may throw anything: script.java reports the error with the script's line. */
@FunctionalInterface
public interface TaskCallback {
	void run() throws Exception;
}
