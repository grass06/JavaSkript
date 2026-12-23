package dev.scriptjava;

/** Why someone can't use a command like that. The message is for them. */
final class Refusal extends Exception {
	Refusal(String reason) {
		// It isn't an error, so nobody needs to know where it came from.
		super(reason, null, false, false);
	}
}
