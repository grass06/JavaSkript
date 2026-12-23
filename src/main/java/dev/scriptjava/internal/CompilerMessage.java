package dev.scriptjava.internal;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toSet;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/** Turns the compiler's messages, which can take many lines, into one line that fits in chat. */
final class CompilerMessage {
	private static final Pattern ANNOTATION = Pattern.compile("@[\\w.]+ ");
	private static final Pattern FULL_CLASS_NAME = Pattern.compile("\\b(?:[a-z_]\\w*\\.)+([A-Z]\\w*)");

	private CompilerMessage() {}

	static String shorten(String message) {
		List<String> lines = message.lines().map(String::strip).toList();
		String first = lines.getFirst();
		StringBuilder text = new StringBuilder(first.endsWith(";") ? first.substring(0, first.length() - 1) : first);
		// What follows "no suitable method" is a list of every method with that name.
		if (!first.startsWith("no suitable ")) addDetails(text, lines.subList(1, lines.size()));
		return shortNames(ANNOTATION.matcher(text).replaceAll("").replaceAll("\\s+", " "));
	}

	private static void addDetails(StringBuilder text, List<String> details) {
		String separator = "; ";
		for (String detail : details) {
			if (detail.startsWith("location:") || detail.startsWith("reason:")) continue;
			if (detail.startsWith("symbol:")) {
				text.append(':').append(detail.substring("symbol:".length()));
			} else {
				text.append(separator).append(detail);
				separator = ", ";
			}
		}
	}

	/** java.lang.String becomes String, unless the message is about two classes with that name. */
	private static String shortNames(String text) {
		Map<String, Set<String>> fullNames = FULL_CLASS_NAME.matcher(text).results()
				.collect(groupingBy(name -> name.group(1), mapping(MatchResult::group, toSet())));
		return FULL_CLASS_NAME.matcher(text)
				.replaceAll(name -> fullNames.get(name.group(1)).size() == 1 ? name.group(1) : name.group());
	}
}
