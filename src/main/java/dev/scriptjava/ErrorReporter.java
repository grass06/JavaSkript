package dev.scriptjava;

import dev.scriptjava.internal.CompileError;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;

/** Says what's wrong with a script, in the console and in the chat of whoever should know. */
final class ErrorReporter {
	private static final int MAX_COMPILE_ERRORS = 20;
	private static final long REPEAT_AFTER_MILLIS = 10_000;
	private static final Pattern PLACE = Pattern.compile("(.+)\\.java line (\\d+)");

	/** One runtime error. It has the type's name instead of the type, which would keep an old script in memory. */
	private record Seen(String fileName, String place, String type) {}

	private record Shown(long time, String text) {}

	private final Platform platform;
	private final LongSupplier clockMillis;
	private final Map<Seen, Shown> lastShown = new HashMap<>();

	ErrorReporter(Platform platform, LongSupplier clockMillis) {
		this.platform = platform;
		this.clockMillis = clockMillis;
	}

	/** @param who also gets the errors in chat, null for all admins */
	void compileErrors(List<CompileError> errors, CommandSender who) {
		for (CompileError error : errors.subList(0, Math.min(errors.size(), MAX_COMPILE_ERRORS))) {
			formatCompileError(error).forEach(this::logError);
			String place = error.file() + " line " + error.line();
			tell(who, clickable(Component.text(title(error), NamedTextColor.RED), place));
			if (!code(error).isEmpty()) tell(who, clickable(markedCode(error), place));
		}
		if (errors.size() > MAX_COMPILE_ERRORS) {
			String more = "...and " + (errors.size() - MAX_COMPILE_ERRORS) + " more errors.";
			logError(more);
			tell(who, Component.text(more, NamedTextColor.RED));
		}
	}

	/**
	 * Reports an error in something that someone just started.
	 *
	 * @param place where it happened, like "Shop.java line 8"
	 * @param running like "load", or empty when the place says enough
	 * @param who also gets the error in chat, null for all admins
	 */
	void startError(String place, String running, Throwable error, CommandSender who) {
		String text = formatError(place, running, error);
		platform.log(Level.SEVERE, text, error);
		tell(who, clickable(Component.text(text, NamedTextColor.RED), place));
	}

	/**
	 * Reports an error in something the script registered. The same error only shows once in a while, because an event or
	 * timer can fail many times a second.
	 *
	 * @param fileName the script's
	 * @param place where it happened, like "Shop.java line 8"
	 * @param running like "PlayerJoinEvent" or "/spawn"
	 */
	void runtimeError(String fileName, String place, String running, Throwable error) {
		Seen seen = new Seen(fileName, place, unwrap(error).getClass().getName());
		String text = formatError(place, running, error);
		long now = clockMillis.getAsLong();
		synchronized (lastShown) {
			if (unwrap(error).getStackTrace().length == 0) {
				// When an error happens thousands of times, Java leaves out where it was and what it says.
				var last = lastOfItsKind(seen);
				if (last != null) {
					seen = last.getKey();
					text = last.getValue().text;
				}
			}
			Shown last = lastShown.get(seen);
			if (last != null && now - last.time < REPEAT_AFTER_MILLIS) return;
			lastShown.put(seen, new Shown(now, text));
		}
		platform.log(Level.SEVERE, text, error);
		platform.tellAdmins(clickable(Component.text(text, NamedTextColor.RED), place));
	}

	/** In the game, a click on it goes to that line of the script. */
	private static Component clickable(Component text, String place) {
		Matcher parts = PLACE.matcher(place);
		if (!parts.matches() || parts.group(2).equals("0")) return text;
		return text.clickEvent(ClickEvent.runCommand("/script edit " + parts.group(1) + " " + parts.group(2)))
				.hoverEvent(Component.text("Click to change it here"));
	}

	private Map.Entry<Seen, Shown> lastOfItsKind(Seen error) {
		return lastShown.entrySet().stream().filter(shown -> shown.getKey().fileName.equals(error.fileName) && shown.getKey().type.equals(error.type))
				.max(Comparator.comparingLong(shown -> shown.getValue().time)).orElse(null);
	}

	/** Shows the script's errors right away again. After a reload a hidden error would look like a fixed one. */
	void forget(String fileName) {
		synchronized (lastShown) {
			lastShown.keySet().removeIf(seen -> seen.fileName.equals(fileName));
		}
	}

	static List<String> formatCompileError(CompileError error) {
		List<String> lines = new ArrayList<>();
		lines.add(title(error));
		String code = code(error);
		if (!code.isEmpty()) {
			lines.add("    " + code);
			lines.add("    " + " ".repeat(columnInCode(error)) + "^");
		}
		return lines;
	}

	static String formatError(String place, String running, Throwable error) {
		Throwable shown = unwrap(error);
		String type = shown.getClass().getSimpleName();
		return "Error in " + place + (running.isEmpty() ? "" : " (" + running + ")") + ": " + type + message(shown);
	}

	private static String message(Throwable error) {
		StackTraceElement[] trace = error.getStackTrace();
		if (error instanceof IllegalMonitorStateException && trace.length > 0 && trace[0].getClassName().equals("java.lang.Object")) {
			// Everything in Java has a method with that name. People who know Skript use it.
			return ": wait is for something else in Java. Use pause(...) in steps(() -> { ... }), or later(...).";
		}
		return error.getMessage() == null ? "" : ": " + error.getMessage().strip().replaceAll("\\s*\\R\\s*", " ");
	}

	/** Errors in static fields arrive wrapped in one that says nothing. */
	private static Throwable unwrap(Throwable error) {
		while ((error instanceof ExceptionInInitializerError || error instanceof InvocationTargetException)
				&& error.getCause() != null) {
			error = error.getCause();
		}
		return error;
	}

	private static String title(CompileError error) {
		return error.file() + (error.line() > 0 ? " line " + error.line() : "") + ": " + error.message();
	}

	private static String code(CompileError error) {
		return error.sourceLine().strip().replace('\t', ' ');
	}

	/** Where the error is in {@link #code}, counted from 0. */
	private static int columnInCode(CompileError error) {
		String line = error.sourceLine();
		int indent = line.length() - line.stripLeading().length();
		return Math.clamp(error.column() - 1 - indent, 0, code(error).length());
	}

	/** The line of code, red from the error on. A caret below it wouldn't line up in the chat's font. */
	private static Component markedCode(CompileError error) {
		String code = code(error);
		int column = columnInCode(error);
		String wrong = code.substring(column);
		return Component.text("  " + code.substring(0, column), NamedTextColor.GRAY).append(wrong.isEmpty()
				? Component.text(" <--", NamedTextColor.RED)
				: Component.text(wrong, NamedTextColor.RED, TextDecoration.UNDERLINED));
	}

	private void logError(String text) {
		platform.log(Level.SEVERE, text, null);
	}

	/** The console already has it in its log. */
	private void tell(CommandSender who, Component message) {
		if (who == null) platform.tellAdmins(message);
		else if (!(who instanceof ConsoleCommandSender)) who.sendMessage(message);
	}
}
