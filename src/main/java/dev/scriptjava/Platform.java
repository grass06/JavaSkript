package dev.scriptjava;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import java.util.function.Consumer;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/** Everything script.java needs from the server, so that loading and reloading can be tested without one. */
interface Platform {
	<E extends Event> void listen(Listener owner, Class<E> type, EventPriority priority, Consumer<? super E> handler);

	void stopListening(Listener owner);

	/** Takes over the names of the command, also when another plugin has them. */
	void registerCommand(CommandTree command);

	/** Gives the names back to who had them. */
	void unregisterCommand(CommandTree command);

	/** Tells online players which commands there are now. */
	void refreshCommands();

	/** One of Minecraft's own types of arguments. */
	ArgumentType<?> minecraftType(MinecraftType type);

	/** Lets one of those read what was typed. Selectors and locations become something that looks them up. */
	default Object read(MinecraftType type, StringReader typed, Object source) throws CommandSyntaxException {
		return minecraftType(type).parse(typed, source);
	}

	Task runLater(long delay, Runnable body);

	Task runTimer(long delay, long period, Runnable body);

	Task runAsync(Runnable body);

	/** Runs something on the main thread as soon as possible. */
	void runSync(Runnable body);

	/** The time of day, for things that also count while the server is off. */
	long currentMillis();

	/** Everyone who's online. */
	List<Player> players();

	/** Everyone who's online and not hidden from this one. */
	default List<Player> playersSeenBy(CommandSender sender) {
		return players().stream().filter(player -> !(sender instanceof Player viewer) || viewer.canSee(player)).toList();
	}

	List<String> worldNames();

	/** The world with one of these names. */
	World world(String name);

	/** Every item, like "diamond_sword". */
	List<String> itemNames();

	/** A chest that isn't in the world. */
	Inventory createInventory(InventoryHolder holder, int size, Component title);

	/** An empty one. The player doesn't see it yet. */
	Board createBoard(Player player);

	/** @param error may be null */
	void log(Level level, String message, Throwable error);

	/** Sends a message to every online player who may manage scripts. */
	void tellAdmins(Component message);
}
