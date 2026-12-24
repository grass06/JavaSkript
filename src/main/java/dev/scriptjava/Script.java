package dev.scriptjava;

import java.util.List;
import java.util.stream.Stream;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * A script. Make a file in the scripts folder with a class of the same name that extends this, and say in {@link #load}
 * what it does. Everything that's registered with the methods below goes away by itself when the script reloads.
 *
 * <p>The static ones don't belong to one script, so all code can use them.
 */
public abstract class Script {
	/** The variables. All scripts share them, and they're still there after a reload or restart. */
	public static final Variables vars = new Variables();

	private final ScriptRuntime runtime = ScriptRuntime.forNewScript();

	/** Runs when the script loads. */
	public abstract void load();

	/** Runs when the script unloads: before a reload, when it's disabled, and when the server stops. */
	public void unload() {}

	/** Runs code when an event happens: {@code on(PlayerJoinEvent.class, event -> ...)}. */
	public <E extends Event> void on(Class<E> event, EventCallback<? super E> code) {
		on(event, EventPriority.NORMAL, code);
	}

	/** Runs code when an event happens. LOWEST goes first and MONITOR last. */
	public <E extends Event> void on(Class<E> event, EventPriority priority, EventCallback<? super E> code) {
		runtime.listen(event, priority, code);
	}

	/**
	 * Makes a command that players and the console can use. The name can say what has to follow after it, and then the
	 * code only runs when that's right: {@code command("give <player> <item> [amount]", (sender, args) -> ...)}.
	 */
	public ScriptCommand command(String name, CommandCallback code) {
		return runtime.add(ScriptCommand.withWords(name, code));
	}

	/**
	 * Makes a command and gives its code the arguments by their names: {@code command("launch", "<targets> <speed:vector>",
	 * (sender, args) -> ... args.entities("targets") ... args.vector("speed") ...)}.
	 */
	public ScriptCommand command(String name, String arguments, ArgsCallback code) {
		return runtime.add(ScriptCommand.withArgs(name, arguments, code));
	}

	/** Makes a command that only players can use: {@code playerCommand("pay <player> <amount>", (player, args) -> ...)}. */
	public ScriptCommand playerCommand(String name, PlayerCommandCallback code) {
		return runtime.add(ScriptCommand.withWords(name, code));
	}

	/** Like the other one, and the code gets the arguments by their names: {@code args.player("target")}. */
	public ScriptCommand playerCommand(String name, String arguments, PlayerArgsCallback code) {
		return runtime.add(ScriptCommand.withArgs(name, arguments, code));
	}

	/** Runs code once, after a delay in ticks: {@code later(seconds(5), () -> ...)}. */
	public Task later(long delay, TaskCallback code) {
		return runtime.later("later", delay, code);
	}

	/** Runs code again and again, for the first time after one period: {@code every(minutes(1), () -> ...)}. */
	public Task every(long period, TaskCallback code) {
		return every(period, _ -> code.run());
	}

	/** Runs code again and again, until it calls cancel: {@code every(seconds(1), timer -> ... timer.cancel() ...)}. */
	public Task every(long period, TimerCallback code) {
		return runtime.every(period, code);
	}

	/**
	 * Runs code a number of times, with a pause in between: {@code repeat(10, ticks(2), i -> ...)}. The number counts
	 * along, from 0.
	 */
	public Task repeat(int times, long pause, RepeatCallback code) {
		return repeat(times, pause, (i, _) -> code.run(i));
	}

	/** Like the other one, and the code can stop it: {@code repeat(10, ticks(2), (i, timer) -> ... timer.cancel() ...)}. */
	public Task repeat(int times, long pause, RepeatTimerCallback code) {
		return runtime.repeat(times, pause, code);
	}

	/**
	 * Makes a chest with buttons in it: {@code menu("<green>Shop", 3).button(13, Material.BREAD, "<gold>Bread", player ->
	 * ...).open(player)}. It can have 1 to 6 rows.
	 */
	public Menu menu(String title, int rows) {
		return runtime.menu(title, rows);
	}

	/**
	 * Shows lines on the right side of a player's screen: {@code sidebar(player, "<gold>My server", "Kills: 5", "Ping: 20
	 * ms")}. There's room for 15. Use it again when something changed, and only that is sent.
	 */
	public void sidebar(Player player, String title, String... lines) {
		sidebar(player, title, List.of(lines));
	}

	/** Like the other one, with the lines in a list. */
	public void sidebar(Player player, String title, List<String> lines) {
		runtime.sidebar(player, placeholders(player, title), lines.stream().map(line -> placeholders(player, line)).toList());
	}

	/** Takes this script's sidebar away from a player. */
	public void hideSidebar(Player player) {
		runtime.hideSidebar(player);
	}

	/**
	 * Makes a placeholder that has something else for each player: {@code placeholder("coins", player ->
	 * vars.of(player).getInt("coins"))}. In text it's {@code %script_coins%}, also in other plugins when PlaceholderAPI is
	 * installed.
	 */
	public void placeholder(String name, PlayerPlaceholderCallback code) {
		runtime.placeholder(name, true, code);
	}

	/** Like the other one, for what's the same for everyone: {@code placeholder("online", () -> players().size())}. */
	public void placeholder(String name, PlaceholderCallback code) {
		runtime.placeholder(name, false, _ -> code.value());
	}

	/**
	 * Runs slow code, like reading files or websites, without stopping the server. Most of the Bukkit API doesn't work
	 * there: go back with {@link #sync}.
	 */
	public Task async(TaskCallback code) {
		return runtime.async(code);
	}

	/** Goes back to the server's main thread from {@link #async}. */
	public Task sync(TaskCallback code) {
		return runtime.later("sync", 0, code);
	}

	/** Writes something to the console, with the script's name in front. */
	public void log(Object message) {
		runtime.log(String.valueOf(message));
	}

	/** The script's name: its file without ".java", with the folder when it's in one. */
	public String name() {
		return runtime.name();
	}

	public static long ticks(long amount) {
		return amount;
	}

	/** That many seconds, in ticks. */
	public static long seconds(double amount) {
		return Math.round(amount * 20);
	}

	/** That many minutes, in ticks. */
	public static long minutes(double amount) {
		return seconds(amount * 60);
	}

	/** That many hours, in ticks. */
	public static long hours(double amount) {
		return minutes(amount * 60);
	}

	/** Sends a message with MiniMessage colours to everyone: {@code broadcast("<gold>Hello")}. */
	public static void broadcast(String text) {
		// With placeholders in it, it isn't the same for everyone.
		if (Placeholders.areIn(text)) send(Bukkit.getServer(), text);
		else Bukkit.broadcast(text(text));
	}

	/** Sends a message with MiniMessage colours to someone: {@code send(player, "<green>Welcome!")}. */
	public static void send(Audience to, String text) {
		if (!Placeholders.areIn(text)) {
			to.sendMessage(text(text));
			return;
		}
		to.forEachAudience(one -> one.sendMessage(text(placeholders(one instanceof Player player ? player : null, text))));
	}

	/** Turns text with MiniMessage colours into the component that Paper's methods want. */
	public static Component text(String text) {
		return MiniMessage.miniMessage().deserialize(Placeholders.withoutStops(text));
	}

	/**
	 * Makes {@code <red>}, {@code %player_name%} and the like show as typed. Use it around what players wrote before you
	 * send it.
	 */
	public static String escape(String text) {
		// Not only whole tags: together with other text, half a tag can become one.
		return Placeholders.stop(text.replace("\\", "\\\\").replace("<", "\\<"));
	}

	/**
	 * Fills in placeholders, like {@code %player_name%} of PlaceholderAPI and the ones of scripts. {@link #send}, {@link
	 * #broadcast} and sidebars already do that, so this is for other text: {@code
	 * player.sendActionBar(text(placeholders(player, "Ping: %player_ping%")))}.
	 *
	 * @param player who it's about. Null leaves out the ones that need a player
	 */
	public static String placeholders(OfflinePlayer player, String text) {
		return Placeholders.fill(player, text);
	}

	/** Lets a player use a command with a cooldown again right away. For a subcommand it's {@code "kit daily"}. */
	public static void resetCooldown(String command, OfflinePlayer player) {
		Cooldown.reset(ScriptCommand.cleanFullName(command), player.getUniqueId());
	}

	/** The world with this name, or null. */
	public static World world(String name) {
		return Bukkit.getWorld(name);
	}

	/** The online player with exactly this name, or null. */
	public static Player player(String name) {
		return Bukkit.getPlayerExact(name);
	}

	/** Everyone who's online now. */
	public static List<Player> players() {
		return List.copyOf(Bukkit.getOnlinePlayers());
	}

	/** Runs a command as the console. */
	public static void console(String command) {
		Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command.startsWith("/") ? command.substring(1) : command);
	}

	/**
	 * Makes an item with a name and lines below it, both with MiniMessage colours:
	 * {@code item(Material.BREAD, "<gold>Bread", "<gray>Costs $5")}.
	 */
	public static ItemStack item(Material type, String name, String... lore) {
		ItemStack item = ItemStack.of(type);
		item.editMeta(meta -> {
			meta.customName(upright(name));
			if (lore.length > 0) meta.lore(Stream.of(lore).map(Script::upright).toList());
		});
		return item;
	}

	/** Minecraft writes the names of items in italics, unless they say something about it themselves. */
	private static Component upright(String text) {
		return text(text).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
	}

	/** script.java itself, for Bukkit methods that want a plugin. */
	public static Plugin plugin() {
		return JavaPlugin.getPlugin(ScriptJava.class);
	}
}
