package dev.scriptjava;

/** Code that runs again and again, and can stop that with {@code timer.cancel()}. */
@FunctionalInterface
public interface TimerCallback {
	void run(Task timer) throws Exception;
}
