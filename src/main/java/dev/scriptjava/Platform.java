package dev.scriptjava;

import com.destroystokyo.paper.profile.ProfileProperty;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Merchant;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.util.BlockVector;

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

	/** @return what takes the recipe away again */
	Runnable addRecipe(String script, ScriptRecipe recipe);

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

	/** Whether everything of the server works on this thread. */
	boolean isMainThread();

	/** Runs something on another thread where also everything of the server works. The main thread has to wait meanwhile. */
	void runBeside(Runnable body);

	/** The time of day, for things that also count while the server is off. */
	long currentMillis();

	/** Everyone who's online. */
	List<Player> players();

	/** What someone holds and wears. Armor in a hand doesn't count, like in the game. */
	List<ItemStack> itemsInUse(Player player);

	/** Everyone who's online and not hidden from this one. */
	default List<Player> playersSeenBy(CommandSender sender) {
		return players().stream().filter(player -> !(sender instanceof Player viewer) || viewer.canSee(player)).toList();
	}

	/** Someone with this name who was here before, also when they aren't now. Null when there's nobody. */
	OfflinePlayer knownPlayer(String name);

	List<String> worldNames();

	/** The world with one of these names. */
	World world(String name);

	/** The folder of the main world. */
	Path levelFolder();

	/** One of the folders in plugins/script.java. */
	Path folder(String name);

	/** The text of a file that's in Minecraft itself, like "version.json". Null when there's none. */
	String gameFile(String path);

	/** When the server started. */
	long startMillis();

	/** Null when the server doesn't know it. */
	Biome biome(NamespacedKey key);

	/** How long the edges of the boxes are where all blocks have the same biome. */
	int biomeSize();

	/** Every item, like "diamond_sword". */
	List<String> itemNames();

	/** An item with a name and lines below it. */
	ItemStack item(Material type, String name, String... lore);

	/** Lets players wear an item there. */
	void makeWearable(ItemStack item, EquipmentSlot slot);

	/**
	 * Changes what a player looks like who wears it.
	 *
	 * @return false when nobody can wear it
	 */
	boolean setArmor(ItemStack item, NamespacedKey look);

	void showForm(Player player, Form form);

	void showCode(Player player, CodeWindow window);

	/** Closes a form or a window with code, if there's still one open. */
	void closeForm(Player player);

	/** Whether that part of the world is loaded now. */
	boolean isLoaded(Location place);

	/** @param prepare changes it before anyone sees it */
	<E extends Entity> E spawn(Location place, Class<E> type, Consumer<? super E> prepare);

	/** Like the other one, but with what the game gives to mobs like that, for example the bow of a skeleton. */
	<E extends LivingEntity> E spawnMob(Location place, Class<E> type, Consumer<? super E> prepare);

	/** Everything of this type in the loaded parts of all worlds. */
	<E extends Entity> List<E> entities(Class<E> type);

	/**
	 * Changes how strong a mob is.
	 *
	 * @param health 0 for as much as it has
	 * @param speed 1 is normal, like with the size
	 */
	void strengthen(LivingEntity mob, double health, double speed, double size);

	/** From 0 to 1. */
	double healthLeft(LivingEntity mob);

	/**
	 * A map that has nothing on it yet.
	 *
	 * @param id the one that a map for the same thing had before, or null
	 */
	PictureMap pictureMap(Integer id);

	/** Gives it the skin of the player with this name. */
	void setSkin(Mannequin mannequin, String player);

	/** Writes a box of blocks to a file. The corner is the one with the lowest numbers. */
	void saveBlocks(String name, Location corner, int sizeX, int sizeY, int sizeZ);

	/** Puts them back, also somewhere else, and says how many there are in each direction. */
	BlockVector restoreBlocks(String name, Location corner);

	/** Code that puts them into new parts of a world. */
	ThingCallback<Spot> building(String name);

	/** What's in a bundle or in a box like that of a shulker, and nothing for other items. */
	List<ItemStack> itemsIn(ItemStack item);

	/**
	 * Opens the window of a villager.
	 *
	 * @return who the player trades with, or null when another plugin said no
	 */
	Merchant openTrades(Player player, Component title, List<MerchantRecipe> trades);

	/** A chest that isn't in the world. */
	Inventory createInventory(InventoryHolder holder, int size, Component title);

	/** An empty one. The player doesn't see it yet. */
	Board createBoard(Player player);

	/** Changes what everyone sees above a player's head. Null for the usual name. */
	void showNameTag(Player player, NameTag tag);

	/** @return asks Minecraft's servers for the skin of a player. That takes a while, and it's null when there's none */
	Supplier<ProfileProperty> skin(String name);

	/** Changes what a player looks like until they leave. Null for their own skin. */
	void showSkin(Player player, ProfileProperty skin);

	/** Whether {@link #putAway} was called, also before a restart. */
	boolean hasPutAway(Player player);

	/** Keeps what a player has now and where they are, in their own data. */
	void putAway(Player player);

	/** Makes a player like someone new: nothing in the inventory, full health and so on. */
	void clearThings(Player player);

	/** Like {@link #clearThings}, for the end of a game. They keep the items, levels and effects that they get from now on. */
	void clearForPrizes(Player player);

	/** Brings a player back to how they were when their things were put away. */
	void giveBack(Player player);

	/** @return false when the player didn't come through a proxy */
	boolean sendToServer(Player player, String server);

	/**
	 * Gives a player permissions until they leave.
	 *
	 * @param names in small letters, and whether they have it
	 * @return takes them back
	 */
	Runnable givePermissions(Player player, Map<String, Boolean> names);

	/** @param error may be null */
	void log(Level level, String message, Throwable error);

	/** Sends a message to every online player who may manage scripts. */
	void tellAdmins(Component message);
}
