package dev.scriptjava;

import dev.scriptjava.ScriptBuilder.Build;
import dev.scriptjava.ScriptBuilder.Shared;
import dev.scriptjava.ScriptBuilder.Version;
import dev.scriptjava.internal.CompileError;
import dev.scriptjava.internal.CompiledClass;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compiles the code of /script run. That can be a value like "1 + 2", statements, or statements with a value at the end.
 * Only the compiler can tell which one it is, so this tries them one after the other.
 */
final class CodeBuilder {
	/** What messages say instead of a file name. */
	static final String PLACE = "/script run";
	private static final String CLASS_NAME = "RunCode";
	private static final String NOT_A_STATEMENT = "not a statement";
	/** Strings are in it because they can have // in them. With *+ instead of * a long one doesn't overflow the stack. */
	private static final Pattern STRING_OR_COMMENT = Pattern.compile(
			"(\"(?:\\\\.|[^\"\\\\])*+\"|'(?:\\\\.|[^'\\\\])*+')|//.*|/\\*.*?\\*/");

	private final ScriptBuilder builder;

	CodeBuilder(ScriptBuilder builder) {
		this.builder = builder;
	}

	/** @return a {@link TypedCode}, or the first thing that's wrong with the code */
	Build build(String code, Shared shared) {
		String bare = hide(code, false).stripTrailing();
		String withoutEnd = bare.replaceFirst("[;\\s]+$", "");
		int last = lastStatement(hide(withoutEnd, true));
		String withEnd = bare.endsWith(";") || bare.endsWith("}") ? bare : bare + ";";

		Build value = compile(returning(withoutEnd, 0), shared);
		if (works(value)) return value;
		Build lastValue = last == 0 ? value : compile(returning(withoutEnd, last), shared);
		if (works(lastValue)) return lastValue;
		Build statements = compile("if (true) {\n" + withEnd + "\n} return NOTHING; }", shared);
		if (works(statements)) return statements;
		// In a method that returns something, Java doesn't allow a "return;".
		Build withReturn = compile("go(); return NOTHING; } void go() throws Throwable {\n" + withEnd + "\n}", shared);
		if (works(withReturn)) return withReturn;

		// The error only makes sense for what the code was meant to be.
		Build meant = hasError(statements, "incompatible types: missing return value") ? withReturn
				: !hasError(statements, NOT_A_STATEMENT) ? statements
				: !hasError(value, NOT_A_STATEMENT) ? value
				: !hasError(lastValue, NOT_A_STATEMENT) ? lastValue : statements;
		return new Build(CLASS_NAME, null, List.of(inCode(meant.errors().getFirst(), code)));
	}

	/** Replaces comments with spaces, and strings too if you want. Everything else stays where it is. */
	private static String hide(String code, boolean strings) {
		return STRING_OR_COMMENT.matcher(code).replaceAll(found -> found.group(1) != null && !strings
				? Matcher.quoteReplacement(found.group()) : " ".repeat(found.end() - found.start()));
	}

	/** Where the last statement starts. A ; between brackets doesn't count, that's in a loop or in code for later. */
	private static int lastStatement(String code) {
		int depth = 0;
		for (int i = code.length() - 1; i >= 0; i--) {
			switch (code.charAt(i)) {
				case ')', '}' -> depth++;
				case '(', '{' -> depth--;
				case ';' -> {
					if (depth == 0) return i + 1;
				}
				default -> {}
			}
		}
		return 0;
	}

	/** The end of a method that returns the last part of the code, after it ran what's before that. */
	private static String returning(String code, int last) {
		return "\n" + code.substring(0, last) + "\nreturn\n" + " ".repeat(last) + code.substring(last) + "\n; }";
	}

	/** @param rest what comes after the start of the method, with the code on line 2 or 4 of it all */
	private Build compile(String rest, Shared shared) {
		Build build = builder.build(CLASS_NAME, "public class " + CLASS_NAME
				+ " extends TypedCode { protected Object run() throws Throwable { " + rest + " }", shared);
		if (!works(build)) return build;
		// Without a file, errors don't show the line of a class that nobody knows about.
		Map<String, CompiledClass> classes = new HashMap<>(build.version().classes());
		classes.replaceAll((_, type) -> new CompiledClass(null, type.bytes()));
		return new Build(CLASS_NAME, new Version(classes, build.version().mainClass(), build.version().parent()), List.of());
	}

	private static boolean works(Build build) {
		return build.version() != null;
	}

	private static boolean hasError(Build build, String message) {
		return build.errors().stream().anyMatch(error -> error.message().equals(message));
	}

	/** An error on another line is about something that's missing at the end of the code. */
	private static CompileError inCode(CompileError error, String code) {
		if (error.line() == 0) return new CompileError(PLACE, error.message());
		int column = error.line() == 2 || error.line() == 4 ? error.column() : code.length() + 1;
		return new CompileError(PLACE, 0, column, error.message(), code);
	}
}
