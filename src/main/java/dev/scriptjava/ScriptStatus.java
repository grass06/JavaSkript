package dev.scriptjava;

/** @param detail what's wrong with a failed script, otherwise empty */
record ScriptStatus(String name, State state, String detail) {
	enum State {
		LOADED,
		/** It has an error. An older version of it may still be running. */
		FAILED,
		/** It was added after the last reload. */
		NEW,
		DISABLED,
		/** It isn't a script but code that scripts use. */
		SHARED
	}
}
