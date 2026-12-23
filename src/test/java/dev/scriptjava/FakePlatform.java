package dev.scriptjava;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/** A server that only exists in memory: it remembers what was registered and has its own clock. */
final class FakePlatform implements Platform {
	record Listening(Listener owner, Class<? extends Event> type, EventPriority priority, Consumer<Event> handler) {}

	record Log(Level level, String message, Throwable error) {}

	static final class FakeTask implements Task {
		final long delay;
		final long period;
		private final Runnable body;
		private long next;
		private boolean cancelled;

		private FakeTask(long now, long delay, long period, Runnable body) {
			this.delay = delay;
			this.period = period;
			this.body = body;
			next = now + Math.max(1, delay);
		}

		@Override
		public void cancel() {
			cancelled = true;
		}

		@Override
		public boolean isCancelled() {
			return cancelled;
		}
	}

	static final class FakeBoard implements Board {
		String title;
		final String[] lines = new String[15];
		/** Everything that was sent. */
		final List<String> sent = new ArrayList<>();
		boolean visible;
		boolean removed;

		@Override
		public void title(Component title) {
			this.title = FakeSender.plain(title);
			sent.add("title " + this.title);
		}

		@Override
		public void line(int line, Component text) {
			lines[line] = text == null ? null : FakeSender.plain(text);
			sent.add(line + " " + lines[line]);
		}

		@Override
		public void show() {
			visible = true;
		}

		@Override
		public void remove() {
			removed = true;
		}
	}

	final Map<Player, FakeBoard> boards = new HashMap<>();
	final List<Listening> listeners = new ArrayList<>();
	final List<Command> commands = new ArrayList<>();
	final List<FakeTask> tasks = new ArrayList<>();
	final List<Log> logs = new ArrayList<>();
	final List<String> adminMessages = new ArrayList<>();
	final List<Player> online = new ArrayList<>();
	final List<String> worlds = new ArrayList<>();
	final List<String> items = new ArrayList<>();
	int refreshes;
	/** When set, async work waits for {@link #finishAsync}. */
	boolean deferAsync;
	/** When set, new tasks are an error, like when the plugin is turned off at that very moment. */
	boolean refuseTasks;
	private final Deque<Runnable> waiting = new ArrayDeque<>();
	private long now;

	void fire(Event event) {
		List.copyOf(listeners).stream()
				.filter(listening -> listening.type.isInstance(event))
				.sorted(Comparator.comparing(Listening::priority))
				.forEach(listening -> listening.handler.accept(event));
	}

	void tick(int ticks) {
		for (int i = 0; i < ticks; i++) {
			now++;
			for (FakeTask task : List.copyOf(tasks)) {
				if (task.cancelled || task.next > now) continue;
				if (task.period > 0) task.next = now + task.period;
				else tasks.remove(task);
				task.body.run();
			}
			tasks.removeIf(FakeTask::isCancelled);
		}
	}

	void finishAsync() {
		while (!waiting.isEmpty()) waiting.poll().run();
	}

	/** Threads can also finish in another order than they started. */
	void finishNewestAsyncFirst() {
		while (!waiting.isEmpty()) waiting.pollLast().run();
	}

	Command command(String name) {
		return commands.stream().filter(command -> command.getName().equals(name)).findFirst().orElse(null);
	}

	List<String> logged() {
		return logs.stream().map(Log::message).toList();
	}

	@Override
	@SuppressWarnings("unchecked")
	public <E extends Event> void listen(Listener owner, Class<E> type, EventPriority priority, Consumer<? super E> handler) {
		listeners.add(new Listening(owner, type, priority, (Consumer<Event>) handler));
	}

	@Override
	public void stopListening(Listener owner) {
		listeners.removeIf(listening -> listening.owner == owner);
	}

	@Override
	public void registerCommand(Command command) {
		commands.add(command);
	}

	@Override
	public void unregisterCommand(Command command) {
		commands.remove(command);
	}

	@Override
	public void refreshCommands() {
		refreshes++;
	}

	@Override
	public Task runLater(long delay, Runnable body) {
		return add(delay, 0, body);
	}

	@Override
	public Task runTimer(long delay, long period, Runnable body) {
		return add(delay, period, body);
	}

	private Task add(long delay, long period, Runnable body) {
		if (refuseTasks) throw new IllegalStateException("Plugin attempted to register task while disabled");
		FakeTask task = new FakeTask(now, delay, period, body);
		tasks.add(task);
		return task;
	}

	@Override
	public Task runAsync(Runnable body) {
		FakeTask task = new FakeTask(now, 0, 0, body);
		if (deferAsync) waiting.add(() -> {
			if (!task.cancelled) body.run();
		});
		else body.run();
		return task;
	}

	@Override
	public void runSync(Runnable body) {
		body.run();
	}

	/** Starts at a time that isn't 0, and goes on with the ticks. */
	@Override
	public long currentMillis() {
		return 1_000_000 + now * 50;
	}

	@Override
	public List<Player> players() {
		return List.copyOf(online);
	}

	@Override
	public List<String> worldNames() {
		return List.copyOf(worlds);
	}

	@Override
	public List<String> itemNames() {
		return List.copyOf(items);
	}

	@Override
	public Inventory createInventory(InventoryHolder holder, int size, Component title) {
		return new FakeInventory(holder, size, title).inventory();
	}

	@Override
	public Board createBoard(Player player) {
		FakeBoard board = new FakeBoard();
		boards.put(player, board);
		return board;
	}

	@Override
	public void log(Level level, String message, Throwable error) {
		logs.add(new Log(level, message, error));
	}

	@Override
	public void tellAdmins(Component message) {
		adminMessages.add(FakeSender.plain(message));
	}
}
