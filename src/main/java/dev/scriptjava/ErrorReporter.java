package dev.scriptjava;

import dev.scriptjava.internal.CompileError;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;

/** Says what's wrong with a script, in the console and in the chat of whoever should know. */
final class ErrorReporter {
	private static final int MAX_COMPILE_ERRORS = 20;
	private static final long REPEAT_AFTER_MILLIS = 10_000;

	/** One runtime error. It has the type's name instead of the type, which would keep an old script in memory. */
	private record Seen(String fileName, int line, String type) {}

	private final Platform platform;
	private final LongSupplier clockMillis;
	private final Map<Seen, Long> lastShown = new HashMap<>();

	ErrorReporter(Platform platform, LongSupplier clockMillis) {
		this.platform = platform;
		this.clockMillis = clockMillis;
	}

	/** @param who also gets the errors in chat, may be null */
	void compileErrors(String fileName, List<CompileError> errors, CommandSender who) {
		for (CompileError error : errors.subList(0, Math.min(errors.size(), MAX_COMPILE_ERRORS))) {
			formatCompileError(fileName, error).forEach(this::logError);
			tell(who, Component.text(title(fileName, error), NamedTextColor.RED));
			if (!code(error).isEmpty()) tell(who, markedCode(error));
		}
		if (errors.size() > MAX_COMPILE_ERRORS) {
			String more = "...and " + (errors.size() - MAX_COMPILE_ERRORS) + " more errors.";
			logError(more);
			tell(who, Component.text(more, NamedTextColor.RED));
		}
	}

	/**
	 * @param line where it happened in the script, or -1
	 * @param who also gets the error in chat, may be null
	 */
	void loadError(String fileName, int line, Throwable error, CommandSender who) {
		String text = formatError(fileName, line, "load", error);
		platform.log(Level.SEVERE, text, error);
		tell(who, Component.text(text, NamedTextColor.RED));
	}

	/**
	 * Reports an error in something the script registered. The same error only shows once in a while, because an event or
	 * timer can fail many times a second.
	 *
	 * @param line where it happened in the script, or -1
	 * @param where what was running, like "PlayerJoinEvent" or "/spawn"
	 */
	void runtimeError(String fileName, int line, String where, Throwable error) {
		Seen seen = new Seen(fileName, line, unwrap(error).getClass().getName());
		long now = clockMillis.getAsLong();
		synchronized (lastShown) {
			Long last = lastShown.get(seen);
			if (last != null && now - last < REPEAT_AFTER_MILLIS) return;
			lastShown.put(seen, now);
		}
		String text = formatError(fileName, line, where, error);
		platform.log(Level.SEVERE, text, error);
		platform.tellAdmins(Component.text(text, NamedTextColor.RED));
	}

	/** Shows the script's errors right away again. After a reload a hidden error would look like a fixed one. */
	void forget(String fileName) {
		synchronized (lastShown) {
			lastShown.keySet().removeIf(seen -> seen.fileName.equals(fileName));
		}
	}

	static List<String> formatCompileError(String fileName, CompileError error) {
		List<String> lines = new ArrayList<>();
		lines.add(title(fileName, error));
		String code = code(error);
		if (!code.isEmpty()) {
			lines.add("    " + code);
			lines.add("    " + " ".repeat(columnInCode(error)) + "^");
		}
		return lines;
	}

	static String formatError(String fileName, int line, String where, Throwable error) {
		Throwable shown = unwrap(error);
		String type = shown.getClass().getSimpleName();
		String message = shown.getMessage() == null ? "" : ": " + shown.getMessage().strip().replaceAll("\\s*\\R\\s*", " ");
		return "Error in " + fileName + (line > 0 ? " line " + line : "") + " (" + where + "): " + type + message;
	}

	/** Errors in static fields arrive wrapped in one that says nothing. */
	private static Throwable unwrap(Throwable error) {
		while ((error instanceof ExceptionInInitializerError || error instanceof InvocationTargetException)
				&& error.getCause() != null) {
			error = error.getCause();
		}
		return error;
	}

	private static String title(String fileName, CompileError error) {
		return fileName + (error.line() > 0 ? " line " + error.line() : "") + ": " + error.message();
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
	private static void tell(CommandSender who, Component message) {
		if (who != null && !(who instanceof ConsoleCommandSender)) who.sendMessage(message);
	}
}
