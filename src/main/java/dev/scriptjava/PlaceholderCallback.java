package dev.scriptjava;

/** What a placeholder has that's the same for everyone. */
@FunctionalInterface
public interface PlaceholderCallback {
	/** @return a number, text with MiniMessage colours, or anything else that can be text. Null is empty text */
	Object value() throws Exception;
}
