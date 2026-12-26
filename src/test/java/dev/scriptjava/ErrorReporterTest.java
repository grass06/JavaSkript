package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.scriptjava.internal.CompileError;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Test;

class ErrorReporterTest {
	private static final String LINE = "\t\tevent.getPlayer().sendMesage(\"hi\");";
	private static final CompileError TYPO =
			new CompileError("Welcome.java", 12, LINE.indexOf(".sendMesage") + 1, "cannot find symbol: method sendMesage(String)", LINE);

	private final FakePlatform platform = new FakePlatform();
	private long now = 1_000_000;
	private final ErrorReporter reporter = new ErrorReporter(platform, () -> now);

	@Test
	void formatsACompileErrorWithACaret() {
		assertEquals(List.of(
				"Welcome.java line 12: cannot find symbol: method sendMesage(String)",
				"    event.getPlayer().sendMesage(\"hi\");",
				"                     ^"), ErrorReporter.formatCompileError(TYPO));
	}

	@Test
	void tabsInsideALineKeepTheCaretInPlace() {
		assertEquals(List.of("A.java line 1: x", "    int a = b;", "            ^"),
				ErrorReporter.formatCompileError(new CompileError("A.java", 1, 10, "x", "\tint\ta = b;")));
	}

	@Test
	void noPositionMeansNoLineNumber() {
		assertEquals(List.of("Welcome.java: something is off"),
				ErrorReporter.formatCompileError(new CompileError("Welcome.java", "something is off")));
	}

	@Test
	void formatsRuntimeErrors() {
		Throwable error = new IllegalStateException("no\n  world");
		assertEquals("Error in Welcome.java line 12 (PlayerJoinEvent): IllegalStateException: no world",
				ErrorReporter.formatError("Welcome.java line 12", "PlayerJoinEvent", error));
		assertEquals("Error in Welcome.java (load): NullPointerException",
				ErrorReporter.formatError("Welcome.java", "load", new NullPointerException()));
		assertEquals("Error in /script run: IllegalStateException: no world", ErrorReporter.formatError("/script run", "", error));
	}

	@Test
	void namesTheErrorInsideAWrapper() {
		assertEquals("Error in Welcome.java line 3 (load): IllegalStateException: no world",
				ErrorReporter.formatError("Welcome.java line 3", "load", new ExceptionInInitializerError(new IllegalStateException("no world"))));
	}

	@Test
	void compileErrorsGoToTheConsoleAndToWhoAsked() {
		FakeSender steve = FakeSender.player("Steve");
		reporter.compileErrors(List.of(TYPO), steve.sender());
		assertEquals(ErrorReporter.formatCompileError(TYPO), platform.logged());
		assertEquals(List.of("Welcome.java line 12: cannot find symbol: method sendMesage(String)",
				"  event.getPlayer().sendMesage(\"hi\");"), steve.messages());
	}

	@Test
	void chatColoursTheRestOfTheLineRed() {
		FakeSender steve = FakeSender.player("Steve");
		reporter.compileErrors(List.of(TYPO), steve.sender());
		Component line = steve.received.get(1);
		assertEquals(NamedTextColor.GRAY, line.color());
		assertEquals(NamedTextColor.RED, line.children().getFirst().color());
		assertEquals(".sendMesage(\"hi\");", FakeSender.plain(line.children().getFirst()));

		reporter.compileErrors(List.of(new CompileError("A.java", 1, 10, "';' expected", "int a = 1")), steve.sender());
		assertEquals("  int a = 1 <--", steve.messages().getLast());
	}

	@Test
	void chatTextKeepsAngleBrackets() {
		FakeSender steve = FakeSender.player("Steve");
		reporter.compileErrors(List.of(new CompileError("A.java", 1, 1, "ArrayList<Integer> isn't a List<red>", "List<red> a;")), steve.sender());
		assertEquals(List.of("A.java line 1: ArrayList<Integer> isn't a List<red>", "  List<red> a;"), steve.messages());
	}

	@Test
	void showsTwentyErrorsThenCounts() {
		List<CompileError> errors = new ArrayList<>();
		IntStream.rangeClosed(1, 23).forEach(line -> errors.add(new CompileError("A.java", line, 0, "e", "")));
		FakeSender steve = FakeSender.player("Steve");
		reporter.compileErrors(errors, steve.sender());
		assertEquals(21, steve.messages().size());
		assertEquals("A.java line 20: e", steve.messages().get(19));
		assertEquals("...and 3 more errors.", steve.messages().getLast());
		assertEquals("...and 3 more errors.", platform.logged().getLast());
	}

	@Test
	void consoleIsNotToldTwice() {
		FakeSender console = FakeSender.console();
		reporter.compileErrors(List.of(TYPO), console.sender());
		reporter.startError("Welcome.java line 3", "load", new IllegalStateException("x"), console.sender());
		assertEquals(List.of(), console.messages());
		assertEquals(4, platform.logs.size());
		assertEquals(List.of(), platform.adminMessages);
	}

	@Test
	void withoutAnyoneInParticularAdminsHearIt() {
		reporter.compileErrors(List.of(TYPO), null);
		reporter.startError("Welcome.java line 3", "load", new IllegalStateException("x"), null);
		assertEquals(4, platform.logs.size());
		assertEquals(List.of("Welcome.java line 12: cannot find symbol: method sendMesage(String)", "  event.getPlayer().sendMesage(\"hi\");",
				"Error in Welcome.java line 3 (load): IllegalStateException: x"), platform.adminMessages);
	}

	/** Everyone who comes from Skript tries it. */
	@Test
	void saysWhatToUseForWait() {
		Throwable error = assertThrows(IllegalMonitorStateException.class, () -> new Object().wait(5));
		assertEquals("Error in A.java line 3 (/hi): IllegalMonitorStateException: wait is for something else in Java. Use pause(...) in"
				+ " steps(() -> { ... }), or later(...).", ErrorReporter.formatError("A.java line 3", "/hi", error));
		assertEquals("Error in A.java (/hi): IllegalMonitorStateException", ErrorReporter.formatError("A.java", "/hi", new IllegalMonitorStateException()));
	}

	@Test
	void loadErrorsGoToTheConsoleAndToWhoAsked() {
		FakeSender steve = FakeSender.player("Steve");
		Throwable error = new IllegalStateException("x");
		reporter.startError("Welcome.java line 3", "load", error, steve.sender());
		assertEquals(List.of("Error in Welcome.java line 3 (load): IllegalStateException: x"), steve.messages());
		assertEquals(steve.messages(), platform.logged());
		assertSame(error, platform.logs.getFirst().error());
	}

	/** After an error happened thousands of times, Java saves time and leaves out where it was. */
	@Test
	void errorsWithoutAStackAreTheSameAsBefore() {
		Throwable error = new ArithmeticException("/ by zero");
		Throwable later = new ArithmeticException();
		later.setStackTrace(new StackTraceElement[0]);
		reporter.runtimeError("Moon.java", "Moon.java line 5", "terrain", error);
		reporter.runtimeError("Moon.java", "Moon.java", "terrain", later);
		assertEquals(List.of("Error in Moon.java line 5 (terrain): ArithmeticException: / by zero"), platform.logged());
		now += 10_000;
		reporter.runtimeError("Moon.java", "Moon.java", "terrain", later);
		assertEquals("Error in Moon.java line 5 (terrain): ArithmeticException: / by zero", platform.logged().getLast());
		assertEquals(2, platform.logs.size());
		// Nothing's known about this one.
		reporter.runtimeError("Mars.java", "Mars.java", "terrain", later);
		assertEquals("Error in Mars.java (terrain): ArithmeticException", platform.logged().getLast());
	}

	@Test
	void sameErrorIsShownOnceEveryTenSeconds() {
		String text = "Error in A.java line 3 (every): IllegalStateException: x";
		reporter.runtimeError("A.java", "A.java line 3", "every", new IllegalStateException("x"));
		now += 9_999;
		reporter.runtimeError("A.java", "A.java line 3", "every", new IllegalStateException("x"));
		assertEquals(List.of(text), platform.adminMessages);
		assertEquals(List.of(text), platform.logged());

		reporter.runtimeError("A.java", "A.java line 4", "every", new IllegalStateException("x"));
		reporter.runtimeError("A.java", "A.java line 3", "every", new NullPointerException());
		reporter.runtimeError("B.java", "B.java line 3", "every", new IllegalStateException("x"));
		assertEquals(4, platform.adminMessages.size());

		now += 1;
		reporter.runtimeError("A.java", "A.java line 3", "every", new IllegalStateException("x"));
		assertEquals(5, platform.adminMessages.size());
	}

	@Test
	void aReloadedScriptsErrorsShowAgain() {
		reporter.runtimeError("A.java", "A.java line 3", "every", new IllegalStateException("x"));
		reporter.runtimeError("B.java", "B.java line 3", "every", new IllegalStateException("x"));
		reporter.forget("A.java");
		reporter.runtimeError("A.java", "A.java line 3", "every", new IllegalStateException("x"));
		reporter.runtimeError("B.java", "B.java line 3", "every", new IllegalStateException("x"));
		assertEquals(3, platform.adminMessages.size());
	}
}
