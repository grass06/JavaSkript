package dev.scriptjava;

import dev.scriptjava.internal.ScriptClassLoader;
import dev.scriptjava.internal.StackLines;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PrimitiveIterator;
import java.util.Queue;
import java.util.SequencedMap;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.stream.IntStream;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Runs one version of a script, and takes away everything it registered when that version has to go. */
final class ScriptRuntime {
	/** For the script whose constructor is running: it has no parameters, so this is how it finds its runtime. */
	private static final ThreadLocal<ScriptRuntime> CREATING = new ThreadLocal<>();

	private final String name;
	private final String fileName;
	private final Platform platform;
	private final ErrorReporter reporter;
	private final ScriptClassLoader loader;

	private final Listener listener = new Listener() {};
	/** By name, in the order they were registered. */
	private final SequencedMap<String, CommandTree> commands = new LinkedHashMap<>();
	private final Queue<ScriptCommand> newCommands = new ConcurrentLinkedQueue<>();
	/** The ones that still have to run. Scripts can also start and stop them from async code, so hold its lock. */
	private final Set<RunningTask> tasks = new HashSet<>();
	private boolean hasMenus;
	/** Null until it's used. */
	private Sidebars sidebars;
	/** Null until its load() is done. */
	private volatile Script script;
	private volatile boolean closed;

	ScriptRuntime(String name, String fileName, Platform platform, ErrorReporter reporter, ScriptClassLoader loader) {
		this.name = name;
		this.fileName = fileName;
		this.platform = platform;
		this.reporter = reporter;
		this.loader = loader;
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
		if (hasMenus) {
			for (Player player : platform.players()) {
				if (Menu.of(player.getOpenInventory().getTopInventory(), this) != null) player.closeInventory();
			}
		}
		if (sidebars != null) sidebars.hideAll();
		Placeholders.removeAll(this);
		platform.stopListening(listener);
		if (commands.isEmpty()) return;
		// The other way around, so that a name that was taken twice goes back to its first owner.
		commands.reversed().values().forEach(platform::unregisterCommand);
		commands.clear();
		platform.refreshCommands();
	}

	boolean isRunning() {
		return !closed;
	}

	/** @return whether the code ran without an error */
	boolean run(String where, TaskCallback code) {
		if (closed) return false;
		try {
			code.run();
			return true;
		} catch (Throwable error) {
			reporter.runtimeError(fileName, StackLines.place(error, fileName, loader), where, error);
			return false;
		}
	}

	<E extends Event> void listen(Class<E> type, EventPriority priority, EventCallback<? super E> code) {
		if (closed) return;
		platform.listen(listener, type, priority, event -> run(type.getSimpleName(), () -> code.run(event)));
	}

	/** The command exists as soon as load() is done. After load() it's there in the next tick. */
	ScriptCommand add(ScriptCommand command) {
		newCommands.add(command);
		// The options are set after this returns. In load() there's time for that, after it one tick is enough.
		if (script != null) later("command", 1, this::registerCommands);
		return command;
	}

	private void registerCommands() {
		if (newCommands.isEmpty()) return;
		Map<String, List<RunningCommand>> byName = new LinkedHashMap<>();
		for (ScriptCommand options = newCommands.poll(); options != null; options = newCommands.poll()) {
			byName.computeIfAbsent(options.name, _ -> new ArrayList<>()).add(new RunningCommand(options, this, platform));
		}
		byName.forEach((name, added) -> {
			CommandTree before = commands.remove(name);
			if (before != null) {
				platform.unregisterCommand(before);
				added.addAll(0, before.commands);
			}
			CommandTree command = new CommandTree(name, added, platform);
			platform.registerCommand(command);
			commands.put(name, command);
		});
		platform.refreshCommands();
	}

	Task later(String where, long delay, TaskCallback code) {
		return track(task -> platform.runLater(Math.max(0, delay), () -> finish(task, where, code)));
	}

	Task every(long period, TimerCallback code) {
		long ticks = Math.max(1, period);
		return track(task -> platform.runTimer(ticks, ticks, () -> run("every", () -> code.run(task))));
	}

	Task repeat(int times, long pause, RepeatTimerCallback code) {
		PrimitiveIterator.OfInt numbers = IntStream.range(0, times).iterator();
		Task repeating = track(task -> platform.runTimer(0, Math.max(1, pause), () -> {
			int i = numbers.nextInt();
			run("repeat", () -> code.run(i, task));
			if (!numbers.hasNext()) task.cancel();
		}));
		if (times <= 0) repeating.cancel();
		return repeating;
	}

	Menu menu(String title, int rows) {
		if (!hasMenus) {
			hasMenus = true;
			listen(InventoryClickEvent.class, EventPriority.LOWEST, event -> {
				Menu menu = Menu.of(event.getInventory(), this);
				if (menu == null) return;
				event.setCancelled(true);
				menu.clicked((Player) event.getWhoClicked(), event.getRawSlot(), event.getClick());
			});
			listen(InventoryDragEvent.class, EventPriority.LOWEST, event -> {
				if (Menu.of(event.getInventory(), this) != null) event.setCancelled(true);
			});
		}
		return new Menu(this, platform, title, rows);
	}

	void sidebar(Player player, String title, List<String> lines) {
		if (closed) return;
		if (sidebars == null) {
			sidebars = new Sidebars(platform);
			listen(PlayerQuitEvent.class, EventPriority.MONITOR, event -> sidebars.hide(event.getPlayer()));
		}
		sidebars.show(player, title, lines);
	}

	void hideSidebar(Player player) {
		if (sidebars != null) sidebars.hide(player);
	}

	void placeholder(String name, boolean perPlayer, PlayerPlaceholderCallback code) {
		if (!closed) Placeholders.add(name, this, perPlayer, code);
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
}
