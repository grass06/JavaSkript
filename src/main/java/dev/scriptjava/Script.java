package dev.scriptjava;

import java.awt.image.BufferedImage;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.util.Ticks;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BlockVector;
import org.bukkit.util.Vector;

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
	public abstract void load() throws Exception;

	/** Runs when the script unloads: before a reload, when it's disabled, and when the server stops. */
	public void unload() throws Exception {}

	/**
	 * Something that people can change without touching the code: {@code private final int goal = setting("goal", 10, "How many
	 * points you need")}. It's in the file settings/(script).yml, and the script loads again when someone saves that.
	 *
	 * @param usual what it is as long as nobody changes it. It can be a number, text, true/false, an enum, a record, or a list
	 *     or map of those
	 * @param comment lines to write above it in the file
	 */
	public <T> T setting(String name, T usual, String... comment) {
		return runtime.setting(name, usual, comment);
	}

	/** Runs code when an event happens: {@code on(PlayerJoinEvent.class, event -> ...)}. */
	public <E extends Event> void on(Class<E> event, EventCallback<? super E> code) {
		on(event, EventPriority.NORMAL, code);
	}

	/** Runs code when an event happens. LOWEST goes first and MONITOR last. */
	public <E extends Event> void on(Class<E> event, EventPriority priority, EventCallback<? super E> code) {
		runtime.on(event, priority, code);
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
		return runtime.every("every", period, code);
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
	 * Runs code that can wait in the middle, with {@link #pause}: {@code steps(() -> { broadcast("Ready?");
	 * pause(seconds(3)); broadcast("Go!"); })}. What's below the steps doesn't wait for them.
	 */
	public Task steps(TaskCallback code) {
		return runtime.steps(null, code);
	}

	/** Like the other one, and it stops when this player leaves. */
	public Task steps(Player player, TaskCallback code) {
		return runtime.steps(player, code);
	}

	/** Waits this many ticks, in the middle of {@link #steps(TaskCallback)}: {@code pause(seconds(3))}. */
	public static void pause(long ticks) {
		inSteps().pause(ticks);
	}

	/** Waits in the middle of steps until something is true. It looks every tick: {@code pauseUntil(() -> player.isOnGround())}. */
	public static void pauseUntil(BooleanSupplier condition) {
		Steps steps = inSteps();
		while (!condition.getAsBoolean()) steps.pause(1);
	}

	private static Steps inSteps() {
		return Steps.current("pause", " Everywhere else there's later(...).");
	}

	/**
	 * Runs code every day at the same time, by the clock of the server's computer: {@code everyDay("20:00", () -> ...)}.
	 * When the server is off then, it runs as soon as it's back.
	 */
	public Task everyDay(String time, TaskCallback code) {
		return runtime.everyDay(time, code);
	}

	/**
	 * Makes a chest with buttons in it: {@code menu("<green>Shop", 3).button(13, Material.BREAD, "<gold>Bread", player ->
	 * ...).open(player)}. It can have 1 to 6 rows.
	 */
	public Menu menu(String title, int rows) {
		return runtime.menu(title, rows);
	}

	/**
	 * Makes a chest that players can put things in: {@code storage("bank", "<gold>Bank", 6).open(player)}. What's in there is
	 * saved in the variables with this name, and everyone who opens it sees the same things. It can have 1 to 6 rows.
	 */
	public Storage storage(String name, String title, int rows) {
		return runtime.storage(name, title, rows);
	}

	/**
	 * Like the other one, but every player has their own: {@code storage(player, "backpack", "<gold>Backpack",
	 * 3).open(player)}.
	 */
	public Storage storage(OfflinePlayer owner, String name, String title, int rows) {
		return runtime.storage(PlayerVariables.fullName(name, owner.getUniqueId()), title, rows);
	}

	/**
	 * Opens an empty chest for a player, and gets what they put in there when they close it: {@code askForItems(player,
	 * "<gold>What do you want to sell?", 3, items -> ...)}. The items are gone then, so give back what you don't want with
	 * {@code player.give(item)}. When the player leaves while it's open, they get everything back.
	 */
	public void askForItems(Player player, String title, int rows, ThingCallback<List<ItemStack>> code) {
		runtime.askForItems(player, title, rows, code);
	}

	/** Like the other one, but it waits for the items. It only works in {@link #steps(Player, TaskCallback) steps}. */
	public List<ItemStack> askForItems(Player player, String title, int rows) {
		return runtime.askForItems(player, title, rows);
	}

	/**
	 * Makes the window that villagers have, with your own trades: {@code trades("<gold>Bob").trade(ItemStack.of(Material.EMERALD,
	 * 5), ItemStack.of(Material.DIAMOND)).open(player)}.
	 */
	public Trades trades(String title) {
		return new Trades(runtime, text(title));
	}

	/**
	 * Makes an item that does something: {@code customItem("wand", item(Material.STICK, "<gold>Wand")).onRightClick(player ->
	 * ...)}. Give it to someone with {@code player.give(wand.item())}. Players keep theirs when the script reloads.
	 *
	 * @param name one word, to recognize it. Players don't see it
	 */
	public ScriptItem customItem(String name, ItemStack item) {
		return runtime.customItem(name, item);
	}

	/**
	 * Makes an enchantment that does something: {@code customEnchant("lightning", "Lightning", 3).onHit((player, target, level)
	 * -> ...)}. Put it on an item with {@code lightning.add(item, 1)}, or give someone {@code lightning.book(1)}. Items keep it
	 * when the script reloads.
	 *
	 * @param name one word, to recognize it. Players don't see it
	 * @param title what players see, before the level
	 * @param levels how many there are, for anvils and enchanting tables
	 */
	public ScriptEnchant customEnchant(String name, String title, int levels) {
		return runtime.customEnchant(name, title, levels);
	}

	/**
	 * Asks a player something in the chat: {@code ask(player, "<yellow>What's your pet called?", answer -> ...)}. What they
	 * write next is the answer, and nobody else sees it. After a minute without one, it doesn't count any more.
	 */
	public void ask(Player player, String question, TextCallback code) {
		runtime.ask(player, textFor(player, question), code);
	}

	/**
	 * Asks a player something in the chat and waits for the answer, in the middle of {@link #steps(TaskCallback)}: {@code
	 * String name = ask(player, "<yellow>What's your pet called?")}. Without an answer in a minute, the steps stop there.
	 */
	public String ask(Player player, String question) {
		return runtime.ask(player, textFor(player, question));
	}

	/**
	 * Makes a window where a player can fill something in: {@code form("Report").text("who", "Who?").button("Send", (player,
	 * answers) -> ... answers.text("who") ...).open(player)}.
	 */
	public Form form(String title) {
		return runtime.form(title);
	}

	/**
	 * Asks a player if they're sure, in a window with "Yes" and "No": {@code confirm(player, "Delete your home?", user ->
	 * ...)}. The code only runs for yes.
	 */
	public void confirm(Player player, String question, PlayerCallback yes) {
		runtime.confirm(player, question, yes, _ -> {});
	}

	/** Asks a player if they're sure and waits for the answer, in the middle of steps: {@code if (confirm(player, "Sure?")) ...}. */
	public boolean confirm(Player player, String question) {
		return runtime.confirm(player, question);
	}

	/**
	 * Makes a player wait before something happens, like a teleport: {@code standStill(player, seconds(3), user ->
	 * user.teleport(home))}. They see how long it still takes. When they walk away or get hurt, the code doesn't run.
	 */
	public void standStill(Player player, long time, PlayerCallback code) {
		runtime.standStill(player, time, code);
	}

	/**
	 * Waits in the middle of steps, and says if the player stood still: {@code if (standStill(player, seconds(3)))
	 * player.teleport(home)}.
	 */
	public boolean standStill(Player player, long time) {
		return runtime.standStill(player, time);
	}

	/**
	 * A box of blocks between two corners: {@code area(corner, otherCorner).onEnter(player -> ...)}. The blocks at the corners
	 * are in it too.
	 */
	public Area area(Location corner, Location otherCorner) {
		return Area.between(runtime, corner, otherCorner);
	}

	/**
	 * A box of blocks around a place, so many in every direction: {@code area(spawn, 50).fullHeight().protect("spawn.build")}.
	 */
	public Area area(Location middle, int blocks) {
		return Area.around(runtime, middle, blocks);
	}

	/** A whole world as an area: {@code area(lobby).protect("lobby.build").peaceful()}. */
	public Area area(World world) {
		return Area.whole(runtime, world);
	}

	/**
	 * Puts blocks somewhere that {@link Area#save} remembered: {@code paste("house", place)}. The place is the lowest corner,
	 * in the north west. It gives you the area where they are now.
	 */
	public Area paste(String name, Location corner) {
		BlockVector size = runtime.platform().restoreBlocks(name, corner);
		return area(corner, corner.clone().add(size.getX() - 1, size.getY() - 1, size.getZ() - 1));
	}

	/** Like the other one, with x, y and z of both corners: {@code area(world("world"), 0, 60, 0, 30, 100, 30)}. */
	public Area area(World world, int x, int y, int z, int otherX, int otherY, int otherZ) {
		return new Area(runtime, world, x, y, z, otherX, otherY, otherZ);
	}

	/**
	 * Makes a biome with its own sky, fog, water, weather, sounds and mobs: {@code customBiome("moon").sky("#000000").stars()}.
	 * Give it to a world with {@code terrain().biome(moon)}, or to a part of one with {@code area.biome(moon)}. Minecraft only
	 * reads biomes when the server starts, so it needs one restart.
	 *
	 * @param name one word, also for commands: {@code script.java:moon}
	 */
	public ScriptBiome customBiome(String name) {
		return runtime.customBiome(name);
	}

	/**
	 * Ground for a world of your own. Say what it's like, and then the name of the world: {@code terrain().height((x, z) ->
	 * 64 + 10 * noise(x, z, 100)).world("moon")}.
	 */
	public Terrain terrain() {
		return new Terrain(runtime, List.of());
	}

	/**
	 * Several kinds of ground in one world: {@code terrain(sea, beach, plains, mountains).world("earth")}. The ones next to each
	 * other here are also neighbours in the world, and there's a slope between them. What you say about all of it counts for
	 * every part that says nothing else.
	 */
	public Terrain terrain(Terrain... parts) {
		if (parts.length == 0) throw new IllegalArgumentException("Which parts? For example terrain(plains, mountains).");
		return new Terrain(runtime, List.of(parts));
	}

	/**
	 * Makes text float in the air: {@code hologram(place, "<gold>Welcome!", "<gray>Have fun")}. The place is the middle of its
	 * bottom. It isn't saved in the world, so make it again in load().
	 */
	public Hologram hologram(Location place, String... lines) {
		return hologram(place, List.of(lines));
	}

	/** Like the other one, with the lines in a list. */
	public Hologram hologram(Location place, List<String> lines) {
		return runtime.add(new Hologram(runtime, place, lines));
	}

	/** Makes an item float in the air. */
	public Hologram hologram(Location place, ItemStack item) {
		return runtime.add(new Hologram(runtime, place, item));
	}

	/**
	 * A picture on maps, from the folder {@code plugins/script.java/pictures}: {@code picture("logo.png", 3).hang(place,
	 * BlockFace.SOUTH)}. It's as high as its shape needs.
	 *
	 * @param width how many maps wide it is. Each one is as big as a block and has 128 x 128 pixels
	 */
	public Picture picture(String file, int width) {
		return runtime.pictures().get(file, width);
	}

	/**
	 * Like the other one, for a picture that your code draws. Use the same name and width again to change what it shows,
	 * everywhere where it hangs and on the maps of players.
	 */
	public Picture picture(String name, BufferedImage image, int width) {
		return runtime.pictures().get(name, image, width);
	}

	/**
	 * Makes someone who stands there and looks like a player: {@code npc(place, "<gold>Bob").skin("Notch").onClick(player ->
	 * ...)}. They aren't saved in the world, so make them again in load().
	 *
	 * @param name what's above the head, or "" for nothing
	 */
	public Npc npc(Location place, String name) {
		return npc(place, name, Mannequin.class);
	}

	/** Like the other one, but it's something else: {@code npc(place, "<gold>Shop", Villager.class)}. */
	public Npc npc(Location place, String name, Class<? extends Entity> type) {
		return runtime.add(new Npc(runtime, place, name, type, null));
	}

	/** Like the other one, and the code changes how it looks: {@code cow -> cow.setBaby()}. It also runs when it comes back. */
	public <E extends Entity> Npc npc(Location place, String name, Class<E> type, Consumer<? super E> look) {
		return runtime.add(new Npc(runtime, place, name, type, made -> look.accept(type.cast(made))));
	}

	/**
	 * Makes your own kind of mob: {@code customMob("king", Zombie.class, "<gold>Zombie King").health(200).damage(10)}. Then use
	 * {@code king.spawn(place)}. They stay in the world when the script reloads.
	 *
	 * @param name one word, to recognize them. Players don't see it
	 * @param type what it is without the script
	 * @param title what's above the head, or "" for nothing
	 */
	public <T extends LivingEntity> ScriptMob<T> customMob(String name, Class<T> type, String title) {
		return customMob(name, type, title, null);
	}

	/** Like the other one, and the code changes each new one before anyone sees it: {@code zombie -> zombie.setBaby()}. */
	public <T extends LivingEntity> ScriptMob<T> customMob(String name, Class<T> type, String title, Consumer<? super T> look) {
		return runtime.customMob(name, type, title, look);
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
	 * Shows a bar at the top of a player's screen: {@code bossBar(player, "<red>Dragon", 0.5)}. How full it is goes from
	 * 0 to 1. Use it again when something changed.
	 */
	public void bossBar(Player player, String text, double progress) {
		bossBar(player, text, progress, BossBar.Color.WHITE);
	}

	/** Like the other one, with a color for the bar: {@code BossBar.Color.RED}. */
	public void bossBar(Player player, String text, double progress, BossBar.Color color) {
		runtime.bossBar(player, textFor(player, text), progress, color);
	}

	/** Takes this script's boss bar away from a player. */
	public void hideBossBar(Player player) {
		runtime.hideBossBar(player);
	}

	/**
	 * Sets the text above and below the list of players that shows with tab: {@code tabList(player, "<gold>My server",
	 * "<gray>play.example.com")}. {@code <newline>} starts another line. Use it again when something changed.
	 */
	public void tabList(Player player, String header, String footer) {
		runtime.tabList(player, placeholders(player, header), placeholders(player, footer));
	}

	/**
	 * Changes what everyone sees above a player's head: {@code nameTag(player, "<red>[Admin] <white><name>")}. Their name is
	 * where {@code <name>} is. It also shows in the list with tab, and when the game itself says something about them. With
	 * {@code ""} there's no name above the head at all. Use it again when something changed.
	 */
	public void nameTag(Player player, String text) {
		runtime.nameTag(player, text);
	}

	/** Gives a player the usual name above their head back. */
	public void resetNameTag(Player player) {
		runtime.resetNameTag(player);
	}

	/**
	 * Gives a player the skin of someone else: {@code skin(player, "Notch")}. Everyone sees it, and it stays until they leave.
	 * The screen of the player flickers once.
	 */
	public void skin(Player player, String name) {
		runtime.skin(player, name);
	}

	/** Gives a player their own skin back. */
	public void resetSkin(Player player) {
		runtime.resetSkin(player);
	}

	/**
	 * Puts everything of a player away for a game: what they carry and wear, their place, health, food, levels, effects and
	 * game mode. Then they're like someone new. {@link #giveBack} brings it back. When they leave, or when the script or the
	 * server stops, that happens by itself.
	 */
	public void putAway(Player player) {
		runtime.putAway(player);
	}

	/**
	 * Gives a player back what {@link #putAway} put away, also their place. Someone who's dead gets it when they respawn.
	 *
	 * @return false when nothing was put away
	 */
	public boolean giveBack(Player player) {
		return runtime.giveBack(player);
	}

	/**
	 * Makes a game with rounds that players join: {@code game("Spleef", 2, 8)} starts with 2 players or more, and 8 can play.
	 * Then say what happens: {@code game.onStart(() -> ...)}, {@code game.onWin(player -> ...)}. Players get in with
	 * {@code game.join(player)}, and the last one in the game wins.
	 */
	public Game game(String name, int least, int most) {
		return runtime.game(name, least, most);
	}

	/**
	 * Sends a player to another server of your network: {@code sendToServer(player, "lobby")}. That needs a proxy like
	 * Velocity, and the name is the one that the server has there.
	 */
	public void sendToServer(Player player, String server) {
		runtime.sendToServer(player, server);
	}

	/**
	 * Gives a player permissions: {@code permissions(player, "minecraft.command.teleport", "my.fly")}. A - in front takes one
	 * away. Use it again when something changed: then they only have the new ones, and without a name all are gone. They stay
	 * until the player leaves or the script unloads.
	 */
	public void permissions(Player player, String... names) {
		permissions(player, List.of(names));
	}

	/** Like the other one, with the permissions in a list. */
	public void permissions(Player player, Collection<String> names) {
		runtime.permissions(player, names);
	}

	/**
	 * Makes a recipe for the crafting table. Each letter stands for an ingredient, and a space is an empty place:
	 * {@code recipe(result, "GGG", "GAG", "GGG").with('G', Material.GOLD_BLOCK).with('A', Material.APPLE)}.
	 */
	public ScriptRecipe recipe(ItemStack result, String firstRow, String... otherRows) {
		return runtime.add(ScriptRecipe.shaped(result, firstRow, otherRows));
	}

	/** Makes a recipe where it doesn't matter what lies where: {@code recipe(result, Material.LEATHER, Material.STRING)}. */
	public void recipe(ItemStack result, Material... ingredients) {
		runtime.add(ScriptRecipe.shapeless(result, List.of(ingredients)));
	}

	/** Like the other one, for ingredients that have to be exactly these items, like the ones a script makes. */
	public void recipe(ItemStack result, ItemStack... ingredients) {
		runtime.add(ScriptRecipe.shapeless(result, List.of(ingredients)));
	}

	/** Makes a recipe for the furnace: {@code furnaceRecipe(ItemStack.of(Material.LEATHER), Material.ROTTEN_FLESH)}. */
	public void furnaceRecipe(ItemStack result, Material ingredient) {
		runtime.add(ScriptRecipe.furnace(result, ingredient));
	}

	/** Like the other one, for an ingredient that has to be exactly this item. */
	public void furnaceRecipe(ItemStack result, ItemStack ingredient) {
		runtime.add(ScriptRecipe.furnace(result, ingredient));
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
		return runtime.async("async", code);
	}

	/** Goes back to the server's main thread from {@link #async}. */
	public Task sync(TaskCallback code) {
		return runtime.later("sync", 0, code);
	}

	/**
	 * Gets text from a website without stopping the server: {@code fetch("https://api.github.com/zen", text ->
	 * broadcast(text))}. The code runs when it's there. Add {@code .onError(error -> ...)} for when it doesn't work.
	 */
	public WebTask fetch(String address, TextCallback code) {
		return fetch(request(address), code);
	}

	/**
	 * Like the other one, for websites that answer with JSON. It becomes the type you say, like a record with the parts you
	 * want: {@code fetch(address, Weather.class, weather -> ...)} with {@code record Weather(String city, double degrees) {}}.
	 */
	public <T> WebTask fetch(String address, Class<T> type, ThingCallback<? super T> code) {
		return fetch(request(address), type, code);
	}

	/**
	 * Gets text from a website and waits for it, in the middle of {@link #steps(TaskCallback)} or in {@link #async}: {@code
	 * String text = fetch("https://api.github.com/zen")}.
	 */
	public String fetch(String address) {
		return fetch(address, String.class);
	}

	/** Like the other one, for JSON: {@code Weather weather = fetch(address, Weather.class)}. */
	public <T> T fetch(String address, Class<T> type) {
		return fetch(request(address), type);
	}

	/**
	 * For {@link #fetch(WebRequest, TextCallback)}, when a website wants more than its address, like a key, or gets something:
	 * {@code request("https://example.com/scores").header("Authorization", "Bearer " + key).post(Map.of("name", "Steve"))}.
	 */
	public static WebRequest request(String address) {
		return new WebRequest(address);
	}

	/** Like the other ones, with more than an address: {@code fetch(request(address).post("Hello"), answer -> log(answer))}. */
	public WebTask fetch(WebRequest request, TextCallback code) {
		return fetch(request, String.class, code::run);
	}

	/** Like the other ones, with more than an address. The answer becomes the type you say. */
	public <T> WebTask fetch(WebRequest request, Class<T> type, ThingCallback<? super T> code) {
		return runtime.fetch(request, type, code);
	}

	/** Waits for the answer like the other one, with more than an address: {@code String answer = fetch(request(address).post("Hello"))}. */
	public String fetch(WebRequest request) {
		return fetch(request, String.class);
	}

	/** Waits for the answer like the other ones, with more than an address. */
	public <T> T fetch(WebRequest request, Class<T> type) {
		return runtime.fetch(request, type);
	}

	/**
	 * Writes something in a channel on Discord: {@code discord(webhook, "The event starts!")}. On Discord you get the address of
	 * a webhook in the settings of the channel, under "Integrations". Whoever has it can write there, so keep it secret.
	 */
	public void discord(String webhook, String message) {
		runtime.discord(webhook, null, message);
	}

	/** Like the other one, but there it looks like this player wrote it. */
	public void discord(String webhook, Player player, String message) {
		runtime.discord(webhook, player, message);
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

	/** A time that's written as text, in ticks: {@code ticks("1h30m")}. */
	public static long ticks(String time) {
		return ArgumentType.Time.ticksIn(time)
				.orElseThrow(() -> new IllegalArgumentException("'" + time + "' isn't a time. Write it like 30s, 5m or 1h30m."));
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
		show(to, text, Audience::sendMessage);
	}

	/** Shows a line above the hotbar for 2 seconds: {@code actionBar(player, "<gray>Height: 64")}. */
	public static void actionBar(Audience to, String text) {
		show(to, text, Audience::sendActionBar);
	}

	/**
	 * Shows big text in the middle of the screen, with a smaller line below it: {@code title(player, "<gold>Welcome!",
	 * "<gray>Have fun")}. Either of them can be empty.
	 */
	public static void title(Audience to, String title, String subtitle) {
		title(to, title, subtitle, Title.DEFAULT_TIMES);
	}

	/**
	 * Like the other one, and says how long it stays, in ticks: {@code title(player, "<red>3", "", seconds(1))}. It
	 * doesn't fade in, so it also works for counting down.
	 */
	public static void title(Audience to, String title, String subtitle, long stay) {
		title(to, title, subtitle, Title.Times.times(Duration.ZERO, Ticks.duration(stay), Ticks.duration(10)));
	}

	private static void title(Audience to, String title, String subtitle, Title.Times times) {
		to.forEachAudience(one -> one.showTitle(Title.title(textFor(one, title), textFor(one, subtitle), times)));
	}

	/**
	 * Opens a book with these pages: {@code book(player, "<red>Rules<newline><black>Be nice", "And have fun")}. They only read
	 * it, and don't get an item. Clicks on the text work too.
	 */
	public static void book(Audience to, String... pages) {
		to.forEachAudience(one -> one.openBook(Book.book(Component.empty(), Component.empty(), Stream.of(pages).map(page -> textFor(one, page)).toList())));
	}

	/**
	 * Plays a sound that only they hear: {@code sound(player, Sound.ENTITY_PLAYER_LEVELUP)}. Use a place instead of the player
	 * for everyone who's near it.
	 */
	public static void sound(Audience to, Sound sound) {
		sound(to, sound, 1, 1);
	}

	/**
	 * Like the other one.
	 *
	 * @param volume how loud it is. 1 is normal
	 * @param pitch how high it is, from 0.5 to 2. 1 is normal
	 */
	public static void sound(Audience to, Sound sound, double volume, double pitch) {
		play(to, net.kyori.adventure.sound.Sound.sound(sound, net.kyori.adventure.sound.Sound.Source.MASTER, (float) volume, (float) pitch));
	}

	/** Plays a sound at a place. Whoever is near hears where it comes from. */
	public static void sound(Location place, Sound sound) {
		sound(place, sound, 1, 1);
	}

	/**
	 * Like the other one.
	 *
	 * @param volume how loud it is. More than 1 is just as loud, but they hear it from farther away
	 * @param pitch how high it is, from 0.5 to 2. 1 is normal
	 */
	public static void sound(Location place, Sound sound, double volume, double pitch) {
		place.getWorld().playSound(place, sound, (float) volume, (float) pitch);
	}

	/**
	 * Plays a sound that the game doesn't have: {@code sound(player, "tada.ogg")}. The file is in the folder
	 * plugins/script.java/pack, and players get it in a resource pack. A long one ends with {@code player.stopAllSounds()}.
	 */
	public static void sound(Audience to, String file) {
		sound(to, file, 1, 1);
	}

	/** Like the other one. The numbers are the same as for {@link #sound(Audience, Sound, double, double)}. */
	public static void sound(Audience to, String file, double volume, double pitch) {
		play(to, net.kyori.adventure.sound.Sound.sound(PackFolder.current.sound(file), net.kyori.adventure.sound.Sound.Source.MASTER, (float) volume, (float) pitch));
	}

	/** Plays a sound that the game doesn't have at a place. Whoever is near hears where it comes from. */
	public static void sound(Location place, String file) {
		sound(place, file, 1, 1);
	}

	/** Like the other one. The numbers are the same as for {@link #sound(Location, Sound, double, double)}. */
	public static void sound(Location place, String file, double volume, double pitch) {
		place.getWorld().playSound(place, PackFolder.current.sound(file).toString(), (float) volume, (float) pitch);
	}

	/** It stays with them when they walk. */
	private static void play(Audience to, net.kyori.adventure.sound.Sound sound) {
		to.forEachAudience(one -> one.playSound(sound, net.kyori.adventure.sound.Sound.Emitter.self()));
	}

	/**
	 * Gives a potion effect: {@code effect(player, PotionEffectType.SPEED, seconds(30), 2)} is Speed II for 30 seconds.
	 *
	 * @param level 1 is the normal one
	 */
	public static void effect(LivingEntity who, PotionEffectType type, long ticks, int level) {
		if (level < 1) throw new IllegalArgumentException("The lowest level of an effect is 1, and not " + level + ".");
		who.addPotionEffect(new PotionEffect(type, (int) Math.min(ticks, Integer.MAX_VALUE), level - 1, false));
	}

	/** Gives a potion effect of the normal level. */
	public static void effect(LivingEntity who, PotionEffectType type, long ticks) {
		effect(who, type, ticks, 1);
	}

	/** Gives a potion effect that stays: {@code effect(player, PotionEffectType.NIGHT_VISION)}. {@code player.removePotionEffect} takes it away. */
	public static void effect(LivingEntity who, PotionEffectType type) {
		effect(who, type, PotionEffect.INFINITE_DURATION, 1);
	}

	private static void show(Audience to, String text, BiConsumer<Audience, Component> how) {
		if (Placeholders.areIn(text)) to.forEachAudience(one -> how.accept(one, textFor(one, text)));
		else how.accept(to, text(text));
	}

	/** With the placeholders of who sees it. */
	static Component textFor(Audience who, String text) {
		return text(placeholders(who instanceof Player player ? player : null, text));
	}

	/** Turns text with MiniMessage colours into the component that Paper's methods want. */
	public static Component text(String text) {
		return MiniMessage.miniMessage().deserialize(Placeholders.withoutStops(text));
	}

	/**
	 * Only the words of a component, without colours: {@code plain(event.message())} is what someone wrote in the chat. Empty
	 * for null, like for the message of someone who joined when there's none.
	 */
	public static String plain(Component text) {
		return text == null ? "" : PlainTextComponentSerializer.plainText().serialize(text);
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
	 * Makes any text fit in the address of a website: {@code "https://example.com/search?q=" + urlEncode(text)}. Use it around
	 * what players wrote.
	 */
	public static String urlEncode(String text) {
		// Only after a ? a + would be a space.
		return URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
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

	/**
	 * The money of a player: {@code if (money(player).take(50)) player.give(sword)}. When the server has a plugin for money
	 * and Vault, it's that. Otherwise script.java has its own.
	 */
	public static PlayerMoney money(OfflinePlayer player) {
		return new PlayerMoney(player);
	}

	/** How an amount of money looks, like $1,250: {@code send(player, "That costs " + money(1250))}. */
	public static String money(Number amount) {
		return PlayerMoney.bank().text(amount.doubleValue());
	}

	/**
	 * Makes a player wait before they can do something again: {@code if (onCooldown("dash", player, seconds(5))) return;}.
	 * It's true while they still have to wait. When not, it's false and the time starts. A restart doesn't change it.
	 */
	public static boolean onCooldown(String name, OfflinePlayer player, long ticks) {
		return new Cooldown(ScriptCommand.cleanFullName(name), ticks).startOrWait(player.getUniqueId());
	}

	/**
	 * How long a player still has to wait, in ticks. 0 when they don't. For a command with a cooldown, the name is the one
	 * of the command.
	 */
	public static long cooldownLeft(String name, OfflinePlayer player) {
		return Math.ceilDiv(Cooldown.left(ScriptCommand.cleanFullName(name), player.getUniqueId()), 50);
	}

	/**
	 * Lets a player do something with a cooldown again right away. For a command it's the command's name, and for a
	 * subcommand {@code "kit daily"}.
	 */
	public static void resetCooldown(String name, OfflinePlayer player) {
		Cooldown.reset(ScriptCommand.cleanFullName(name), player.getUniqueId());
	}

	/** Writes a time in ticks out: {@code timeText(seconds(90))} is "1 minute and 30 seconds". */
	public static String timeText(long ticks) {
		return Cooldown.describe(ticks * 50);
	}

	/** A random whole number, and it can also be the lowest or the highest: {@code random(1, 6)} is a die. */
	public static int random(int lowest, int highest) {
		return (int) ThreadLocalRandom.current().nextLong(Math.min(lowest, highest), Math.max(lowest, highest) + 1L);
	}

	/** A random number with decimals: {@code random(0.5, 1.5)}. */
	public static double random(double lowest, double highest) {
		return lowest == highest ? lowest : ThreadLocalRandom.current().nextDouble(Math.min(lowest, highest), Math.max(lowest, highest));
	}

	/** Picks one of these: {@code random(players())}. Null when there are none. */
	public static <T> T random(Collection<T> things) {
		return things.stream().skip(things.isEmpty() ? 0 : random(0, things.size() - 1)).findFirst().orElse(null);
	}

	/** Picks one of these: {@code random("heads", "tails")}, or {@code random(Material.values())}. */
	@SafeVarargs
	public static <T> T random(T... things) {
		return things.length == 0 ? null : things[random(0, things.length - 1)];
	}

	/**
	 * Picks one of these, the ones with a higher number more often: {@code random(Map.of("bread", 9, "diamond", 1))} is a
	 * diamond in 1 of 10 times. Null when there are none, and what has 0 never comes.
	 */
	public static <T> T random(Map<T, ? extends Number> chances) {
		double all = chances.values().stream().mapToDouble(Number::doubleValue).filter(number -> number > 0).sum();
		double left = ThreadLocalRandom.current().nextDouble() * all;
		T picked = null;
		for (Map.Entry<T, ? extends Number> chance : chances.entrySet()) {
			double number = chance.getValue().doubleValue();
			if (number <= 0) continue;
			picked = chance.getKey();
			left -= number;
			if (left < 0) break;
		}
		return picked;
	}

	/** Is true in that many percent of the times: {@code if (chance(10)) ...}. */
	public static boolean chance(double percent) {
		return ThreadLocalRandom.current().nextDouble(100) < percent;
	}

	/**
	 * A number from about -1 to 1 that changes slowly from place to place, for hills: {@code 64 + 10 * noise(x, z, 100)}. The
	 * same place always has the same number. For other hills, look somewhere else: {@code noise(x + 5000, z, 100)}.
	 *
	 * @param size about how wide the hills are, in blocks
	 */
	public static double noise(double x, double z, double size) {
		return Noise.at(x, z, size);
	}

	/** Like the other one, but it also changes from the bottom to the top, for caves and islands: {@code noise(x, y, z, 50) > 0.3}. */
	public static double noise(double x, double y, double z, double size) {
		return Noise.at(x, y, z, size);
	}

	/**
	 * Places from one to another, one every so many blocks: {@code particles(Particle.FLAME, line(from, to, 0.25))}. Both ends
	 * are in there.
	 */
	public static List<Location> line(Location from, Location to, double distance) {
		return Shapes.line(from, to, distance);
	}

	/** So many places in a flat circle: {@code particles(Particle.FLAME, circle(player.getLocation(), 2, 40))}. */
	public static List<Location> circle(Location middle, double radius, int count) {
		return Shapes.circle(middle, radius, count);
	}

	/**
	 * Like the other one, for a circle that isn't flat. It faces a direction, like the one a player looks in: {@code
	 * circle(place, 1, 30, player.getLocation().getDirection())}.
	 */
	public static List<Location> circle(Location middle, double radius, int count, Vector facing) {
		return Shapes.circle(middle, radius, count, facing);
	}

	/** So many places all around a ball: {@code particles("#55ffff", sphere(player.getLocation(), 3, 200))}. */
	public static List<Location> sphere(Location middle, double radius, int count) {
		return Shapes.sphere(middle, radius, count);
	}

	/** One particle at every place, and they stay there: {@code particles(Particle.FLAME, circle(place, 2, 40))}. */
	public static void particles(Particle particle, Collection<Location> places) {
		Shapes.particles(particle, places);
	}

	/** One particle: {@code particles(Particle.HEART, player.getEyeLocation())}. */
	public static void particles(Particle particle, Location place) {
		Shapes.particles(particle, List.of(place));
	}

	/** Colored dust at every place. A color is like {@code "#ff5555"} or {@code "red"}. */
	public static void particles(String color, Collection<Location> places) {
		Shapes.particles(color, places);
	}

	/** Colored dust at one place. A color is like {@code "#ff5555"} or {@code "red"}. */
	public static void particles(String color, Location place) {
		Shapes.particles(color, List.of(place));
	}

	/** The world with this name, or null. */
	public static World world(String name) {
		return Bukkit.getWorld(name);
	}

	/**
	 * A world with nothing in it, but a few stones at 0 64 0 to stand on: {@code emptyWorld("lobby")}. The first time it's made,
	 * and after that it's loaded, so use it in load(). Nothing lives there by itself, and it never rains.
	 *
	 * <p>It also loads a map that you downloaded, when its folder is next to the folder "world".
	 */
	public static World emptyWorld(String name) {
		return emptyWorld(name, Biome.THE_VOID);
	}

	/** Like the other one, with another biome. Then it can rain, and the animals and monsters from there appear by themselves. */
	public static World emptyWorld(String name, Biome biome) {
		return Worlds.empty(name, biome);
	}

	/** Like the other one, with a biome of your own: {@code emptyWorld("space", customBiome("space").sky("#000000").stars())}. */
	public static World emptyWorld(String name, ScriptBiome biome) {
		return emptyWorld(name, biome.biome());
	}

	/** A world that's flat everywhere, with grass on top: {@code flatWorld("plots")}. The first time it's made, and after that it's loaded. */
	public static World flatWorld(String name) {
		return Worlds.flat(name);
	}

	/**
	 * A world like the normal one, with its own mountains and caves: {@code normalWorld("mining")}. The first time it's made, and
	 * after that it's loaded.
	 */
	public static World normalWorld(String name) {
		return normalWorld(name, World.Environment.NORMAL);
	}

	/** Like the other one, or like the nether or the end: {@code normalWorld("hell", World.Environment.NETHER)}. */
	public static World normalWorld(String name, World.Environment like) {
		return Worlds.normal(name, like);
	}

	/**
	 * Copies a world with everything in it: {@code copyWorld("arena", "arena-1")}. When there's one with the new name already, the
	 * copy takes its place.
	 */
	public static World copyWorld(String from, String to) {
		return Worlds.copy(from, to);
	}

	/**
	 * Deletes a world and its files. Players who are in there go to the spawn of the main world. When there's no world with this
	 * name, nothing happens.
	 */
	public static void deleteWorld(String name) {
		Worlds.delete(name);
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

	/**
	 * Makes an item from the same text as in Minecraft's own /give: {@code item("diamond_sword[damage=5]")}, or {@code
	 * item("bread 3")} for more of them. {@code /script copy hand} writes that for what you hold.
	 */
	public static ItemStack item(String text) {
		return ItemText.read(text);
	}

	/**
	 * Gives an item its own look: {@code texture(item(Material.EMERALD, "<red>Ruby"), "ruby.png")}. That's a picture in the
	 * folder plugins/script.java/pack, or a 3D model that Blockbench exported as JSON. Players get it in a resource pack. It
	 * doesn't change anything else, so a sword stays a sword.
	 *
	 * @return the same item
	 */
	public static ItemStack texture(ItemStack item, String file) {
		NamespacedKey look = PackFolder.current.model(file, item.getType());
		item.editMeta(meta -> meta.setItemModel(look));
		return item;
	}

	/**
	 * A picture for in a text, as high as the letters: {@code send(player, icon("coin.png") + " 5 coins")}. It's in the folder
	 * plugins/script.java/pack, and players get it in a resource pack.
	 */
	public static String icon(String file) {
		return PackFolder.current.icon(file, false);
	}

	/** Like {@link #icon(String)}, but as big as the picture is: {@code title(player, bigIcon("logo.png"), "")}. */
	public static String bigIcon(String file) {
		return PackFolder.current.icon(file, true);
	}

	/**
	 * A picture behind a whole menu. It goes in front of the title: {@code menu(background("shop.png") + "Shop", 3)}. A menu
	 * with 3 rows is 176 x 168 pixels, and each row more is 18 more.
	 */
	public static String background(String file) {
		return PackFolder.current.background(file);
	}

	/**
	 * Makes an item that looks like a player's head, also with a name and lines below it: {@code head(player, "<gold>" +
	 * player.getName())}.
	 */
	public static ItemStack head(OfflinePlayer player, String name, String... lore) {
		ItemStack item = item(Material.PLAYER_HEAD, name, lore);
		item.editMeta(SkullMeta.class, meta -> meta.setOwningPlayer(player));
		return item;
	}

	/**
	 * Makes a head that looks like something else, for example a globe or a cake: {@code head("eyJ0ZXh0dXJlcyI6...",
	 * "<aqua>Worlds")}. There are thousands on minecraft-heads.com, and the first text is what's at "Value" there. It can also
	 * be the name of a player.
	 */
	public static ItemStack head(String look, String name, String... lore) {
		ItemStack item = item(Material.PLAYER_HEAD, name, lore);
		item.editMeta(SkullMeta.class, meta -> meta.setPlayerProfile(Heads.profile(look)));
		return item;
	}

	/**
	 * Lets off a firework, and it doesn't hurt anyone: {@code firework(player.getLocation())}. You can say its colors: {@code
	 * firework(place, Color.RED, Color.WHITE)}.
	 */
	public static Firework firework(Location place, Color... colors) {
		return Fireworks.launch(place, colors);
	}

	/** The item that a script made with {@link #customItem(String, ItemStack)}, also in another script. Null when there's none. */
	public static ScriptItem customItem(String name) {
		return ScriptItem.ALL.named(name);
	}

	/** The enchantment that a script made with {@link #customEnchant(String, String, int)}, also in another script, or null. */
	public static ScriptEnchant customEnchant(String name) {
		return ScriptEnchant.ALL.named(name);
	}

	/** The mob that a script made with {@link #customMob(String, Class, String)}, also in another script. Null when there's none. */
	public static ScriptMob<?> customMob(String name) {
		return ScriptMob.ALL.named(name);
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
