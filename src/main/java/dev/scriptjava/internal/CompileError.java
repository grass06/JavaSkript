package dev.scriptjava.internal;

/**
 * One thing that's wrong with a script's code.
 *
 * @param file like "games/Parkour.java"
 * @param line counted from 1, or 0 when it isn't about one place in the file
 * @param column counted from 1
 * @param sourceLine the line of the file it's about
 */
public record CompileError(String file, int line, int column, String message, String sourceLine) {
	/** For a problem with the whole file. */
	public CompileError(String file, String message) {
		this(file, 0, 0, message, "");
	}
}
