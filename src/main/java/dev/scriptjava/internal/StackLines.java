package dev.scriptjava.internal;

/** Finds where in a script an error happened. */
public final class StackLines {
	private static final int MAX_CAUSES = 20;

	private StackLines() {}

	/**
	 * Says where the script was when the error was thrown, like "Shop.java line 8". In code that scripts share it also
	 * says how it got there: "shared/Money.java line 12, called by Shop.java line 8".
	 *
	 * @param fileName the script's file, for when the error doesn't show a line of it
	 */
	public static String place(Throwable error, String fileName, ScriptClassLoader script) {
		ScriptClassLoader shared = script.getParent() instanceof ScriptClassLoader parent ? parent : null;
		// Causes can point at each other, so this doesn't follow them forever.
		for (int i = 0; error != null && i < MAX_CAUSES; i++) {
			String inShared = null;
			for (StackTraceElement frame : error.getStackTrace()) {
				String line = line(frame, script);
				if (line != null) return inShared == null ? line : inShared + ", called by " + line;
				if (inShared == null && shared != null) inShared = line(frame, shared);
			}
			if (inShared != null) return inShared + ", called by " + fileName;
			error = error.getCause();
		}
		return fileName;
	}

	private static String line(StackTraceElement frame, ScriptClassLoader loader) {
		String file = loader.fileOf(frame.getClassName());
		return file == null || frame.getLineNumber() <= 0 ? null : file + " line " + frame.getLineNumber();
	}
}
