package dev.scriptjava;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.registry.RegistryKey;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.command.UnknownCommandEvent;
import org.bukkit.help.HelpTopic;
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

	private final class ServerCommands implements CommandNames.Known {
		@Override
		public CommandNode<CommandSourceStack> get(String name) {
			return dispatcher().getRoot().getChild(name);
		}

		@Override
		public void put(CommandNode<CommandSourceStack> command) {
			// Two commands with the same name would become one.
			remove(command.getName());
			dispatcher().getRoot().addChild(command);
		}

		@Override
		public void remove(String name) {
			Bukkit.getCommandMap().getKnownCommands().remove(name);
		}
	}

	/** Minecraft's own types read with a "ParseContext" since 26.4. Before that they want who's typing, and this is null. */
	private static final Method PARSE_CONTEXT = findParseContext();

	private final Plugin plugin;
	/** Has all commands of the server. A reload of the server makes a new one. */
	private CommandDispatcher<CommandSourceStack> dispatcher;
	private final CommandNames commandNames = new CommandNames(new ServerCommands());
	private final List<String> itemNames = Registry.MATERIAL.stream()
			.filter(type -> type.isItem() && !type.isAir())
			.map(type -> type.getKey().getKey())
			.sorted()
			.toList();
	private boolean refreshing;

	BukkitPlatform(Plugin plugin) {
		this.plugin = plugin;
		listen(new Listener() {}, UnknownCommandEvent.class, EventPriority.LOW, event -> {
			String help = commandNames.help(event.getCommandLine().replaceFirst("^/", ""), event.getCommandSource());
			if (help != null) event.message(Component.text(help, NamedTextColor.RED));
		});
	}

	/** The server calls this when it starts, and when it reloads and forgot the commands of scripts. */
	void newDispatcher(CommandDispatcher<CommandSourceStack> dispatcher) {
		this.dispatcher = dispatcher;
		commandNames.takeAgain();
		// It writes its own help after this.
		runLater(0, () -> commandNames.all().forEach(command -> {
			removeHelp(topic -> command.names().contains(topic.getName().replaceFirst("^/", "")));
			addHelp(command);
		}));
	}

	@SuppressWarnings("unchecked")
	private CommandDispatcher<CommandSourceStack> dispatcher() {
		if (dispatcher != null) return dispatcher;
		// Another plugin loaded this one while the server was running already.
		Map<String, Command> commands = Bukkit.getCommandMap().getKnownCommands();
		try {
			dispatcher = (CommandDispatcher<CommandSourceStack>) commands.getClass().getMethod("getDispatcher").invoke(commands);
			return dispatcher;
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Restart the server first. Commands only work when script.java was there from the start.", e);
		}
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
	public void registerCommand(CommandTree command) {
		commandNames.take(command);
		addHelp(command);
	}

	@Override
	public void unregisterCommand(CommandTree command) {
		commandNames.giveBack(command);
		removeHelp(topic -> topic instanceof CommandHelp help && help.command == command);
	}

	/** Leaves the help of others alone, when they have a command with the same name. */
	private static void addHelp(CommandTree command) {
		for (String name : command.names()) Bukkit.getHelpMap().addTopic(new CommandHelp(name, command));
	}

	private static void removeHelp(Predicate<HelpTopic> which) {
		Bukkit.getHelpMap().getHelpTopics().removeIf(which);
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
	public ArgumentType<?> minecraftType(MinecraftType type) {
		return switch (type) {
			case PLAYER -> ArgumentTypes.player();
			case PLAYERS -> ArgumentTypes.players();
			case ENTITY -> ArgumentTypes.entity();
			case ENTITIES -> ArgumentTypes.entities();
			// Like /tp: "10" is the middle of that block.
			case LOCATION -> ArgumentTypes.finePosition(true);
			case ITEM -> ArgumentTypes.resource(RegistryKey.ITEM);
			// For the player's game anything can be a name. In its other types, a letter with an accent turns red.
			case WORD -> ArgumentTypes.playerProfiles();
		};
	}

	@Override
	public Object read(MinecraftType type, StringReader typed, Object source) throws CommandSyntaxException {
		if (PARSE_CONTEXT == null || !(source instanceof CommandSourceStack)) return Platform.super.read(type, typed, source);
		try {
			return Platform.super.read(type, typed, PARSE_CONTEXT.invoke(null, source));
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static Method findParseContext() {
		try {
			for (Method method : Class.forName("net.minecraft.commands.ParseContext").getMethods()) {
				if (method.getName().equals("of") && CommandSourceStack.class.isAssignableFrom(method.getParameterTypes()[0])) return method;
			}
		} catch (ClassNotFoundException e) {
			// It's an older version.
		}
		return null;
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
	public World world(String name) {
		return Script.world(name);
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
