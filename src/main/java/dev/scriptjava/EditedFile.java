package dev.scriptjava;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A file that someone changes in the game. The text box there can't show tabs, so they're spaces meanwhile, and of a long
 * file it only has a part at a time.
 */
final class EditedFile {
	/** The most letters in the box. A game can't send more than 16,000 at once. */
	static final int MOST = 15_000;
	/** So many of a long file show at once. The rest is room for new ones. */
	private static final int PART = 10_000;
	/** The box starts at its end, so that's this many lines below the one that it's about. */
	private static final int BELOW = 5;
	private static final String TAB = "    ";

	private final String lineEnd;
	private final boolean hasTabs;
	/** How it was when someone opened it. */
	private final List<String> old;
	private List<String> lines;
	/** What shows: everything from this line to before the other one, counted from 0. */
	private int from;
	private int to;

	/** @param mayHaveTabs some files break with one */
	EditedFile(String text, boolean mayHaveTabs) {
		lineEnd = text.contains("\r\n") ? "\r\n" : "\n";
		old = lines(text);
		lines = old;
		// Without any, it's something new.
		hasTabs = mayHaveTabs && (old.stream().anyMatch(line -> line.startsWith("\t")) || old.stream().noneMatch(line -> line.startsWith("  ")));
	}

	private static List<String> lines(String text) {
		return List.of(text.split("\r\n|[\r\n]", -1));
	}

	String text() {
		return String.join(lineEnd, lines);
	}

	boolean isChanged() {
		return !lines.equals(old);
	}

	/** Puts another text in its place. It isn't what was there when someone opened it. */
	void replace(String text) {
		lines = lines(text);
		show(0);
	}

	/** What's in the box now. */
	String shown() {
		return String.join("\n", lines.subList(from, to).stream().map(EditedFile::withSpaces).toList());
	}

	private static String withSpaces(String line) {
		return line.replace("\t", TAB);
	}

	/** Takes over what someone made of {@link #shown}. */
	void change(String typed) {
		Map<String, String> before = new HashMap<>();
		for (String line : lines.subList(from, to)) before.putIfAbsent(withSpaces(line), line);
		List<String> now = lines(typed).stream().map(line -> before.containsKey(line) ? before.get(line) : withTabs(line)).toList();
		List<String> all = new ArrayList<>(lines.subList(0, from));
		all.addAll(now);
		all.addAll(lines.subList(to, lines.size()));
		lines = List.copyOf(all);
		to = from + now.size();
	}

	private String withTabs(String line) {
		int spaces = line.length() - line.stripLeading().length();
		if (!hasTabs || line.substring(0, spaces).contains("\t")) return line;
		return "\t".repeat(spaces / TAB.length()) + line.substring(spaces - spaces % TAB.length());
	}

	/** Goes to a line, counted from 1. With 0 it's the start, and everything when that fits. */
	void show(int line) {
		if (line <= 0) {
			showFrom(0);
			return;
		}
		int wanted = Math.min(line, lines.size());
		int end = Math.min(wanted + BELOW, lines.size());
		while (startOfPart(end) >= wanted) end--;
		showUpTo(end);
	}

	void showBefore() {
		showUpTo(from);
	}

	void showAfter() {
		showFrom(to);
	}

	private void showUpTo(int end) {
		to = end;
		from = startOfPart(end);
	}

	private void showFrom(int start) {
		from = start;
		to = endOfPart(start);
	}

	private int startOfPart(int end) {
		int start = end - 1;
		for (int left = PART - letters(start); start > 0 && left >= letters(start - 1); start--) left -= letters(start - 1);
		return start;
	}

	private int endOfPart(int start) {
		int end = start + 1;
		for (int left = PART - letters(start); end < lines.size() && left >= letters(end); end++) left -= letters(end);
		return end;
	}

	/** With the end of the line. */
	private int letters(int line) {
		return withSpaces(lines.get(line)).length() + 1;
	}

	boolean hasBefore() {
		return from > 0;
	}

	boolean hasAfter() {
		return to < lines.size();
	}

	/** Whether the box has room for what shows. */
	boolean fits() {
		return shown().length() <= MOST;
	}

	/** The number of the last line that shows. */
	int lastLine() {
		return to;
	}

	/** Like "lines 1 to 100 of 250", and empty when everything shows. */
	String place() {
		return hasBefore() || hasAfter() ? name(from, to) + " of " + lines.size() : "";
	}

	/** What {@link #showBefore} would show. */
	String before() {
		return name(startOfPart(from), from);
	}

	/** What {@link #showAfter} would show. */
	String after() {
		return name(to, endOfPart(to));
	}

	private static String name(int from, int to) {
		return to - from == 1 ? "line " + to : "lines " + (from + 1) + " to " + to;
	}
}
