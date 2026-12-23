package dev.scriptjava;

/** "1 second", but "2 seconds". */
final class Plural {
	private Plural() {}

	static String of(long amount, String what) {
		return amount + " " + what + (amount == 1 ? "" : "s");
	}
}
