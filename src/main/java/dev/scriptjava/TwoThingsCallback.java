package dev.scriptjava;

/** Code that runs when something happens between two things, like a mob and who it hits: {@code (king, target) -> ...}. */
@FunctionalInterface
public interface TwoThingsCallback<A, B> {
	void run(A first, B second) throws Exception;
}
