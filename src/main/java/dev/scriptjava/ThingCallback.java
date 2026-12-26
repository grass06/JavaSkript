package dev.scriptjava;

/** Code that runs when there's something for it, like what a website answered. */
@FunctionalInterface
public interface ThingCallback<T> {
	void run(T thing) throws Exception;
}
