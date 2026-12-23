package dev.scriptjava;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/** The real server. */
final class BukkitPlatform implements Platform {
	private static final Task NOT_STARTED = new Task() {
		@Override
		public void cancel() {}

		@Override
		public boolean isCancelled() {
			return true;
		}
	};

	private record RunningTask(BukkitTask task) implements Task {
		@Override
		public void cancel() {
			task.cancel();
		}

		@Override
		public boolean isCancelled() {
			return task.isCancelled();
		}
	}

	private final Plugin plugin;
	private final CommandNames commandNames = new CommandNames(Bukkit.getCommandMap().getKnownCommands());
	private final List<String> itemNames = Registry.MATERIAL.stream()
			.filter(type -> type.isItem() && !type.isAir())
			.map(type -> type.getKey().getKey())
			.sorted()
			.toList();
	private boolean refreshing;

	BukkitPlatform(Plugin plugin) {
		this.plugin = plugin;
	}

	@Override
	public <E extends Event> void listen(Listener owner, Class<E> type, EventPriority priority, Consumer<? super E> handler) {
		Bukkit.getPluginManager().registerEvent(type, owner, priority, (_, event) -> {
			// Related events share their list of listeners, so others come by here too.
			if (type.isInstance(event)) handler.accept(type.cast(event));
		}, plugin, false);
	}

	@Override
	public void stopListening(Listener owner) {
		HandlerList.unregisterAll(owner);
	}

	@Override
	public void registerCommand(Command command) {
		commandNames.take(command);
	}

	@Override
	public void unregisterCommand(Command command) {
		commandNames.giveBack(command);
	}

	/** The list is big, so a reload that changes it many times only sends it once. */
	@Override
	public void refreshCommands() {
		if (refreshing) return;
		refreshing = true;
		runLater(0, () -> {
			refreshing = false;
			Bukkit.getOnlinePlayers().forEach(Player::updateCommands);
		});
	}

	@Override
	public Task runLater(long delay, Runnable body) {
		return start(() -> Bukkit.getScheduler().runTaskLater(plugin, body, delay));
	}

	@Override
	public Task runTimer(long delay, long period, Runnable body) {
		return start(() -> Bukkit.getScheduler().runTaskTimer(plugin, body, delay, period));
	}

	@Override
	public Task runAsync(Runnable body) {
		return start(() -> Bukkit.getScheduler().runTaskAsynchronously(plugin, body));
	}

	@Override
	public void runSync(Runnable body) {
		runLater(0, body);
	}

	/** The scheduler refuses tasks while the server stops. Nothing would run them anyway. */
	private Task start(Supplier<BukkitTask> task) {
		return plugin.isEnabled() ? new RunningTask(task.get()) : NOT_STARTED;
	}

	@Override
	public long currentMillis() {
		return System.currentTimeMillis();
	}

	@Override
	public List<Player> players() {
		return Script.players();
	}

	@Override
	public List<String> worldNames() {
		return Bukkit.getWorlds().stream().map(World::getName).toList();
	}

	@Override
	public List<String> itemNames() {
		return itemNames;
	}

	@Override
	public Inventory createInventory(InventoryHolder holder, int size, Component title) {
		return Bukkit.createInventory(holder, size, title);
	}

	@Override
	public Board createBoard(Player player) {
		return new BukkitBoard(player);
	}

	@Override
	public void log(Level level, String message, Throwable error) {
		plugin.getLogger().log(level, message, error);
	}

	@Override
	public void tellAdmins(Component message) {
		if (!Bukkit.isPrimaryThread()) {
			runSync(() -> tellAdmins(message));
			return;
		}
		for (Player player : Bukkit.getOnlinePlayers()) {
			if (player.hasPermission("script.admin")) player.sendMessage(message);
		}
	}
}
