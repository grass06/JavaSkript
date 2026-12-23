package dev.scriptjava;

import dev.scriptjava.internal.ScriptClassLoader;
import dev.scriptjava.internal.StackLines;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Function;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

/** Runs one version of a script, and takes away everything it registered when that version has to go. */
final class ScriptRuntime {
	/** For the script whose constructor is running: it has no parameters, so this is how it finds its runtime. */
	private static final ThreadLocal<ScriptRuntime> CREATING = new ThreadLocal<>();

	private final String name;
	private final Platform platform;
	private final Variables variables;
	private final ErrorReporter reporter;
	private final ScriptClassLoader loader;
	private final Plugin plugin;

	private final Listener listener = new Listener() {};
	private final List<Command> commands = new ArrayList<>();
	private final Queue<ScriptCommand> newCommands = new ConcurrentLinkedQueue<>();
	/** The ones that still have to run. Scripts can also start and stop them from async code, so hold its lock. */
	private final Set<RunningTask> tasks = new HashSet<>();
	/** Null until its load() is done. */
	private volatile Script script;
	private volatile boolean closed;

	ScriptRuntime(String name, Platform platform, Variables variables, ErrorReporter reporter, ScriptClassLoader loader,
			Plugin plugin) {
		this.name = name;
		this.platform = platform;
		this.variables = variables;
		this.reporter = reporter;
		this.loader = loader;
		this.plugin = plugin;
	}

	static ScriptRuntime forNewScript() {
		ScriptRuntime runtime = CREATING.get();
		CREATING.remove();
		if (runtime == null) {
			throw new IllegalStateException(
					"Scripts are started by script.java, not with new. Put this one in its own file in the scripts folder.");
		}
		return runtime;
	}

	/**
	 * Creates the script and runs its load(). If that fails, nothing the script registered stays.
	 *
	 * @throws Throwable whatever the script threw
	 */
	Script start(Class<? extends Script> type) throws Throwable {
		try {
			Script created = create(type);
			created.load();
			script = created;
			registerCommands();
			return created;
		} catch (Throwable error) {
			close();
			throw error;
		}
	}

	private Script create(Class<? extends Script> type) throws Throwable {
		Constructor<? extends Script> constructor;
		try {
			constructor = type.getDeclaredConstructor();
		} catch (NoSuchMethodException e) {
			throw new IllegalStateException(type.getSimpleName() + " needs a constructor without parameters.");
		}
		constructor.setAccessible(true);
		CREATING.set(this);
		try {
			return constructor.newInstance();
		} catch (InvocationTargetException e) {
			throw e.getCause();
		} finally {
			CREATING.remove();
		}
	}

	/** Runs the script's unload() if it was loaded, and removes everything it registered. */
	void close() {
		if (closed) return;
		if (script != null) run("unload", script::unload);
		synchronized (tasks) {
			closed = true;
			List.copyOf(tasks).forEach(Task::cancel);
		}
		platform.stopListening(listener);
		if (commands.isEmpty()) return;
		// The other way around, so that a name that was taken twice goes back to its first owner.
		commands.reversed().forEach(platform::unregisterCommand);
		commands.clear();
		platform.refreshCommands();
	}

	/** @return whether the code ran without an error */
	private boolean run(String where, TaskCallback code) {
		if (closed) return false;
		try {
			code.run();
			return true;
		} catch (Throwable error) {
			reporter.runtimeError(name + ".java", StackLines.scriptLine(error, loader), where, error);
			return false;
		}
	}

	<E extends Event> void listen(Class<E> type, EventPriority priority, EventCallback<? super E> code) {
		if (closed) return;
		platform.listen(listener, type, priority, event -> run(type.getSimpleName(), () -> code.run(event)));
	}

	ScriptCommand command(String commandName, CommandCallback code) {
		ScriptCommand command = new ScriptCommand(commandName, code);
		newCommands.add(command);
		// The options are set after this returns. In load() there's time for that, after it one tick is enough.
		if (script != null) later("command", 1, this::registerCommands);
		return command;
	}

	ScriptCommand playerCommand(String commandName, PlayerCommandCallback code) {
		String shownName = ScriptCommand.cleanName(commandName);
		return command(commandName, (sender, args) -> {
			if (sender instanceof Player player) code.run(player, args);
			else refuse(sender, "Only players can use /" + shownName + ".");
		});
	}

	private void registerCommands() {
		if (newCommands.isEmpty()) return;
		for (ScriptCommand options = newCommands.poll(); options != null; options = newCommands.poll()) {
			RunningCommand command = new RunningCommand(options);
			platform.registerCommand(command);
			commands.add(command);
		}
		platform.refreshCommands();
	}

	private static void refuse(CommandSender sender, String reason) {
		sender.sendMessage(Component.text(reason, NamedTextColor.RED));
	}

	Task later(String where, long delay, TaskCallback code) {
		return track(task -> platform.runLater(Math.max(0, delay), () -> finish(task, where, code)));
	}

	Task every(long period, TimerCallback code) {
		long ticks = Math.max(1, period);
		return track(task -> platform.runTimer(ticks, ticks, () -> run("every", () -> code.run(task))));
	}

	Task async(TaskCallback code) {
		return track(task -> platform.runAsync(() -> finish(task, "async", code)));
	}

	private Task track(Function<RunningTask, Task> starter) {
		RunningTask task = new RunningTask();
		synchronized (tasks) {
			if (closed) {
				task.cancelled = true;
			} else {
				tasks.add(task);
				task.handle = starter.apply(task);
			}
		}
		return task;
	}

	/** Runs a task that only runs once. */
	private void finish(RunningTask task, String where, TaskCallback code) {
		synchronized (tasks) {
			tasks.remove(task);
		}
		run(where, code);
	}

	void log(String message) {
		platform.log(Level.INFO, "[" + name + "] " + message, null);
	}

	String name() {
		return name;
	}

	Variables variables() {
		return variables;
	}

	Plugin plugin() {
		return plugin;
	}

	private final class RunningTask implements Task {
		/** Null when the server refused the task, because it's stopping. */
		private Task handle;
		private boolean cancelled;

		@Override
		public void cancel() {
			synchronized (tasks) {
				if (cancelled) return;
				cancelled = true;
				tasks.remove(this);
				if (handle != null) handle.cancel();
			}
		}

		@Override
		public boolean isCancelled() {
			synchronized (tasks) {
				return cancelled;
			}
		}
	}

	private final class RunningCommand extends Command {
		private final ScriptCommand options;

		RunningCommand(ScriptCommand options) {
			super(options.name, options.description, options.usage, options.aliases);
			this.options = options;
			setPermission(options.permission);
		}

		@Override
		public boolean execute(CommandSender sender, String label, String[] args) {
			if (!testPermissionSilent(sender)) {
				refuse(sender, "You don't have permission to use /" + getName() + ".");
			} else if (!run("/" + getName(), () -> options.callback.run(sender, args))) {
				// Most players can't see the error itself, and without this it looks like the command did nothing.
				refuse(sender, "Something went wrong with /" + getName() + ".");
			}
			return true;
		}

		@Override
		public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
			if (!testPermissionSilent(sender)) return List.of();
			if (options.tabCallback == null) return super.tabComplete(sender, alias, args);
			List<String> matching = new ArrayList<>();
			run("tab completion of /" + getName(), () -> {
				Collection<String> all = options.tabCallback.run(sender, args);
				if (all == null) return;
				String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
				all.stream().filter(text -> text.toLowerCase(Locale.ROOT).startsWith(typed)).forEach(matching::add);
			});
			return matching;
		}
	}
}
