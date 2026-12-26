package dev.scriptjava;

/** Code that runs when there's text for it, like the answer of a player. */
@FunctionalInterface
public interface TextCallback {
	void run(String text) throws Exception;
}
