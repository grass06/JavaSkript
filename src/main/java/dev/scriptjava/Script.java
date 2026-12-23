package dev.scriptjava;

import java.util.List;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.plugin.Plugin;

/**
 * A script. Make a file in the scripts folder with a class of the same name that extends this, and say in {@link #load}
 * what it does. Everything that's registered with the methods below goes away by itself when the script reloads.
 */
public abstract class Script {
	private final ScriptRuntime runtime = ScriptRuntime.forNewScript();

	/** The variables. All scripts share them, and they're still there after a reload or restart. */
	protected final Variables vars = runtime.variables();

	/** Runs when the script loads. */
	public abstract void load();

	/** Runs when the script unloads: before a reload, when it's disabled, and when the server stops. */
	public void unload() {}

	/** Runs code when an event happens: {@code on(PlayerJoinEvent.class, event -> ...)}. */
	protected <E extends Event> void on(Class<E> event, EventCallback<? super E> code) {
		on(event, EventPriority.NORMAL, code);
	}

	/** Runs code when an event happens. LOWEST goes first and MONITOR last. */
	protected <E extends Event> void on(Class<E> event, EventPriority priority, EventCallback<? super E> code) {
		runtime.listen(event, priority, code);
	}

	/** Makes a command that players and the console can use. */
	protected ScriptCommand command(String name, CommandCallback code) {
		return runtime.command(name, code);
	}

	/** Makes a command that only players can use. */
	protected ScriptCommand playerCommand(String name, PlayerCommandCallback code) {
		return runtime.playerCommand(name, code);
	}

	/** Runs code once, after a delay in ticks: {@code later(seconds(5), () -> ...)}. */
	protected Task later(long delay, TaskCallback code) {
		return runtime.later("later", delay, code);
	}

	/** Runs code again and again, for the first time after one period: {@code every(minutes(1), () -> ...)}. */
	protected Task every(long period, TaskCallback code) {
		return every(period, _ -> code.run());
	}

	/** Runs code again and again, until it calls cancel: {@code every(seconds(1), timer -> ... timer.cancel() ...)}. */
	protected Task every(long period, TimerCallback code) {
		return runtime.every(period, code);
	}

	/**
	 * Runs slow code, like reading files or websites, without stopping the server. Most of the Bukkit API doesn't work
	 * there: go back with {@link #sync}.
	 */
	protected Task async(TaskCallback code) {
		return runtime.async(code);
	}

	/** Goes back to the server's main thread from {@link #async}. */
	protected Task sync(TaskCallback code) {
		return runtime.later("sync", 0, code);
	}

	protected static long ticks(long amount) {
		return amount;
	}

	/** That many seconds, in ticks. */
	protected static long seconds(double amount) {
		return Math.round(amount * 20);
	}

	/** That many minutes, in ticks. */
	protected static long minutes(double amount) {
		return seconds(amount * 60);
	}

	/** Sends a message with MiniMessage colours to everyone: {@code broadcast("<gold>Hello")}. */
	protected void broadcast(String text) {
		Bukkit.broadcast(text(text));
	}

	/** Sends a message with MiniMessage colours to someone: {@code send(player, "<green>Welcome!")}. */
	protected void send(Audience to, String text) {
		to.sendMessage(text(text));
	}

	/** Turns text with MiniMessage colours into the component that Paper's methods want. */
	protected Component text(String text) {
		return MiniMessage.miniMessage().deserialize(text);
	}

	/** Makes {@code <red>} and the like show as typed. Use it around what players wrote before you send it. */
	protected String escape(String text) {
		return MiniMessage.miniMessage().escapeTags(text);
	}

	/** The world with this name, or null. */
	protected World world(String name) {
		return Bukkit.getWorld(name);
	}

	/** The online player with exactly this name, or null. */
	protected Player player(String name) {
		return Bukkit.getPlayerExact(name);
	}

	/** Everyone who's online now. */
	protected List<Player> players() {
		return List.copyOf(Bukkit.getOnlinePlayers());
	}

	/** Runs a command as the console. */
	protected void console(String command) {
		Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command.startsWith("/") ? command.substring(1) : command);
	}

	/** Writes something to the console, with the script's name in front. */
	protected void log(Object message) {
		runtime.log(String.valueOf(message));
	}

	/** The script's name: its file without ".java", with the folder when it's in one. */
	protected String name() {
		return runtime.name();
	}

	/** script.java itself, for Bukkit methods that want a plugin. */
	protected Plugin plugin() {
		return runtime.plugin();
	}
}
