package dev.scriptjava.internal;

/** Finds where in a script an error happened. */
public final class StackLines {
	private static final int MAX_CAUSES = 20;

	private StackLines() {}

	/** The line of the script that was running when the error was thrown, or -1 when the script wasn't involved. */
	public static int scriptLine(Throwable error, ScriptClassLoader script) {
		// Causes can point at each other, so this doesn't follow them forever.
		for (int i = 0; error != null && i < MAX_CAUSES; i++) {
			for (StackTraceElement frame : error.getStackTrace()) {
				if (frame.getLineNumber() > 0 && script.owns(frame.getClassName())) return frame.getLineNumber();
			}
			error = error.getCause();
		}
		return -1;
	}
}
