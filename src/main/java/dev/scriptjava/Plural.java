package dev.scriptjava;

import java.util.List;

/** Puts words together the way people write them. */
final class Plural {
	private Plural() {}

	/** "1 second", but "2 seconds". */
	static String of(long amount, String what) {
		return amount + " " + what + (amount == 1 ? "" : "s");
	}

	/** "a", "a or b", and "a, b or c". */
	static String list(List<String> things, String lastWord) {
		if (things.size() < 2) return String.join("", things);
		return String.join(", ", things.subList(0, things.size() - 1)) + " " + lastWord + " " + things.getLast();
	}
}
