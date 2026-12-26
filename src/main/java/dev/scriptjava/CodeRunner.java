package dev.scriptjava;

import static dev.scriptjava.CodeBuilder.PLACE;

import dev.scriptjava.ScriptBuilder.Build;
import dev.scriptjava.ScriptBuilder.Shared;
import dev.scriptjava.ScriptBuilder.Version;
import dev.scriptjava.internal.ScriptClassLoader;
import dev.scriptjava.internal.StackLines;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Queue;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * Runs the code of /script run. It can do everything a script can, and what it starts, like a timer, goes on until the
 * next code runs. Use it from the main thread.
 */
final class CodeRunner {
	private static final int MAX_VALUE_LENGTH = 1000;

	private final CodeBuilder builder;
	private final Platform platform;
	private final ErrorReporter reporter;
	/** Starts with the one that's compiled now. They go one after the other, so that they run in the order they were typed. */
	private final Queue<Runnable> waiting = new ArrayDeque<>();
	/** The last code, or null. */
	private ScriptRuntime running;

	CodeRunner(CodeBuilder builder, Platform platform, ErrorReporter reporter) {
		this.builder = builder;
		this.platform = platform;
		this.reporter = reporter;
	}

	/** Runs code and tells the sender its value. Without code it only stops what the last code started. */
	void run(String code, Shared shared, CommandSender sender) {
		waiting.add(() -> {
			if (code.isBlank()) finish(() -> stop(sender));
			else platform.runAsync(() -> {
				Build build = builder.build(code, shared);
				platform.runSync(() -> finish(() -> {
					if (build.version() == null) reporter.compileErrors(build.errors(), sender);
					else start(build.version(), sender);
				}));
			});
		});
		if (waiting.size() == 1) waiting.peek().run();
	}

	private void finish(Runnable lastStep) {
		try {
			lastStep.run();
		} finally {
			waiting.remove();
			if (!waiting.isEmpty()) waiting.peek().run();
		}
	}

	private void stop(CommandSender sender) {
		sender.sendMessage(Component.text(stop()
				? "Stopped what the last code started. Use /script run <code> to run something."
				: "Use /script run <code>, for example /script run players().size()", NamedTextColor.YELLOW));
	}

	/** @return whether there was something to stop */
	boolean stop() {
		if (running == null) return false;
		running.close();
		running = null;
		return true;
	}

	private void start(Version version, CommandSender sender) {
		stop();
		reporter.forget(PLACE);
		ScriptClassLoader loader = version.newLoader();
		running = new ScriptRuntime("run", PLACE, platform, reporter, loader, ScriptSettings.none());
		try {
			TypedCode code = (TypedCode) running.start(loader.loadClass(version.mainClass()).asSubclass(TypedCode.class));
			code.sender = sender;
			code.player = sender instanceof Player player ? player : null;
			sender.sendMessage(answer(code.run()));
		} catch (Throwable error) {
			stop();
			reporter.startError(StackLines.place(error, PLACE, loader), "", error, sender);
		}
	}

	private static Component answer(Object value) {
		// Things that do something, and nothing anyone could read.
		boolean isDone = switch (value) {
			case Task _, ScriptCommand _, ScriptItem _, ScriptRecipe _, ScriptEntity<?> _, Menu _, Form _ -> true;
			case null, default -> value == TypedCode.NOTHING;
		};
		if (isDone) return Component.text("Done.", NamedTextColor.GREEN);
		return Component.text("= ").append(value instanceof Component text ? text
				: Component.text(describe(value), NamedTextColor.GREEN));
	}

	private static String describe(Object value) {
		// Java can show what's in an array, but only when that's inside another one.
		String inBrackets = Arrays.deepToString(new Object[] {value});
		String text = inBrackets.substring(1, inBrackets.length() - 1);
		return text.length() <= MAX_VALUE_LENGTH ? text : text.substring(0, MAX_VALUE_LENGTH) + "...";
	}
}
