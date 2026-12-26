package dev.scriptjava;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.BundleContents;
import io.papermc.paper.datacomponent.item.Equippable;
import io.papermc.paper.datacomponent.item.ItemContainerContents;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Biome;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;
import org.bukkit.command.Command;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.command.UnknownCommandEvent;
import org.bukkit.help.HelpTopic;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MenuType;
import org.bukkit.inventory.Merchant;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.structure.Structure;
import org.bukkit.util.BlockVector;

/** The real server. */
final class BukkitPlatform implements Platform {
	/** Minecraft 26.4. Since then, every block has its own biome. */
	private static final int SMALL_BIOMES = 5136;
	/** How servers talk to the proxy that players came through. In Minecraft it's bungeecord:main, and Velocity knows it too. */
	private static final String PROXY = "BungeeCord";
	private static final List<EquipmentSlot> PLAYER_SLOTS = List.of(EquipmentSlot.HAND, EquipmentSlot.OFF_HAND, EquipmentSlot.HEAD,
			EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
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
	private final BukkitRecipes recipes;
	/** What players looked like before scripts changed it. */
	private final Map<Player, Optional<ProfileProperty>> ownSkins = new WeakHashMap<>();
	private final ServerBoard serverBoard = new ServerBoard();
	/** They stay for a while, because the next ones often come soon. */
	private final Executor besideThreads = new ThreadPoolExecutor(0, Integer.MAX_VALUE, 30, TimeUnit.SECONDS, new SynchronousQueue<>(),
			BukkitPlatform::newBesideThread);
	/** Players who need the list of commands again. */
	private final Set<Player> outdated = new HashSet<>();

	BukkitPlatform(Plugin plugin) {
		this.plugin = plugin;
		recipes = new BukkitRecipes(plugin, this);
		listen(new Listener() {}, UnknownCommandEvent.class, EventPriority.LOW, event -> {
			Component help = commandNames.help(event.getCommandLine().replaceFirst("^/", ""), event.getCommandSource());
			if (help != null) event.message(help.colorIfAbsent(NamedTextColor.RED));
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

	@Override
	public void refreshCommands() {
		refreshCommands(Bukkit.getOnlinePlayers());
	}

	/**
	 * The list is big, so a reload that changes it many times only sends it once. And the server makes it on another thread, which fails when
	 * commands change meanwhile. So this waits until the script is done.
	 */
	private void refreshCommands(Collection<? extends Player> players) {
		boolean first = outdated.isEmpty();
		outdated.addAll(players);
		if (!first || outdated.isEmpty()) return;
		runLater(0, () -> {
			outdated.stream().filter(Player::isOnline).forEach(Player::updateCommands);
			outdated.clear();
		});
	}

	@Override
	public Runnable addRecipe(String script, ScriptRecipe recipe) {
		return recipes.add(script, recipe);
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

	@Override
	public boolean isMainThread() {
		return Bukkit.isPrimaryThread();
	}

	@Override
	public void runBeside(Runnable body) {
		besideThreads.execute(body);
	}

	/** Paper takes every thread of this type for the main one. */
	private static Thread newBesideThread(Runnable body) {
		Thread thread;
		try {
			thread = (Thread) Class.forName("ca.spottedleaf.moonrise.common.util.TickThread").getConstructor(Runnable.class, String.class)
					.newInstance(body, "Script steps");
		} catch (ReflectiveOperationException e) {
			// The code finds out that it isn't on the main thread.
			thread = new Thread(body, "Script steps");
		}
		thread.setDaemon(true);
		return thread;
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
	public OfflinePlayer knownPlayer(String name) {
		Player online = Script.player(name);
		if (online != null) return online;
		// Only looks in the server's own list, so it doesn't have to wait for a website.
		OfflinePlayer known = Bukkit.getOfflinePlayerIfCached(name);
		return known != null && known.hasPlayedBefore() ? known : null;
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
	public Path levelFolder() {
		return Bukkit.getServer().getLevelDirectory();
	}

	@Override
	public Path folder(String name) {
		return plugin.getDataPath().resolve(name);
	}

	@Override
	public String gameFile(String path) {
		try (InputStream file = Bukkit.getServer().getClass().getClassLoader().getResourceAsStream(path)) {
			return file == null ? null : new String(file.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException("Can't read " + path + " of Minecraft: " + e.getMessage(), e);
		}
	}

	@Override
	public long startMillis() {
		return ManagementFactory.getRuntimeMXBean().getStartTime();
	}

	@Override
	public Biome biome(NamespacedKey key) {
		return RegistryAccess.registryAccess().getRegistry(RegistryKey.BIOME).get(key);
	}

	@Override
	@SuppressWarnings("deprecation")
	public int biomeSize() {
		return Bukkit.getUnsafe().getDataVersion() < SMALL_BIOMES ? 4 : 1;
	}

	@Override
	public List<String> itemNames() {
		return itemNames;
	}

	@Override
	public ItemStack item(Material type, String name, String... lore) {
		return Script.item(type, name, lore);
	}

	@Override
	public void makeWearable(ItemStack item, EquipmentSlot slot) {
		Equippable before = item.getData(DataComponentTypes.EQUIPPABLE);
		item.setData(DataComponentTypes.EQUIPPABLE, Equippable.equippable(slot).assetId(before == null ? null : before.assetId()));
	}

	@Override
	public boolean setArmor(ItemStack item, NamespacedKey look) {
		Equippable worn = item.getData(DataComponentTypes.EQUIPPABLE);
		if (worn == null) return false;
		item.setData(DataComponentTypes.EQUIPPABLE, worn.toBuilder().assetId(look));
		return true;
	}

	@Override
	public void showForm(Player player, Form form) {
		BukkitForms.show(player, form);
	}

	@Override
	public void showCode(Player player, CodeWindow window) {
		BukkitForms.show(player, window);
	}

	@Override
	public void closeForm(Player player) {
		player.closeDialog();
	}

	@Override
	public boolean isLoaded(Location place) {
		return place.isWorldLoaded() && place.isChunkLoaded();
	}

	@Override
	public <E extends Entity> E spawn(Location place, Class<E> type, Consumer<? super E> prepare) {
		// Without the random things, like zombies that ride on chickens.
		return place.getWorld().spawn(place, type, false, prepare);
	}

	@Override
	public <E extends LivingEntity> E spawnMob(Location place, Class<E> type, Consumer<? super E> prepare) {
		return place.getWorld().spawn(place, type, true, mob -> {
			// Some spiders have a rider.
			mob.getPassengers().forEach(Entity::remove);
			if (mob.getVehicle() != null) mob.getVehicle().remove();
			prepare.accept(mob);
		});
	}

	@Override
	public <E extends Entity> List<E> entities(Class<E> type) {
		return Bukkit.getWorlds().stream().flatMap(world -> world.getEntitiesByClass(type).stream()).toList();
	}

	@Override
	public PictureMap pictureMap(Integer id) {
		return new BukkitPictureMap(id);
	}

	@Override
	public void strengthen(LivingEntity mob, double health, double speed, double size) {
		if (health > 0) {
			AttributeInstance most = mob.getAttribute(Attribute.MAX_HEALTH);
			// The game makes some zombies stronger than others.
			most.getModifiers().forEach(most::removeModifier);
			most.setBaseValue(health);
			if (most.getValue() < health) {
				throw new IllegalArgumentException("The most health that a mob can have here is " + most.getValue() + ", and not " + health
						+ ". That's in the server's spigot.yml: settings.attribute.maxHealth.max.");
			}
			mob.setHealth(health);
		}
		multiply(mob.getAttribute(Attribute.MOVEMENT_SPEED), speed);
		multiply(mob.getAttribute(Attribute.FLYING_SPEED), speed);
		multiply(mob.getAttribute(Attribute.SCALE), size);
	}

	/** @param attribute null when mobs like this don't have it */
	private static void multiply(AttributeInstance attribute, double times) {
		if (attribute != null && times != 1) attribute.setBaseValue(attribute.getBaseValue() * times);
	}

	@Override
	public List<ItemStack> itemsInUse(Player player) {
		List<ItemStack> items = new ArrayList<>();
		for (EquipmentSlot slot : PLAYER_SLOTS) {
			ItemStack item = player.getInventory().getItem(slot);
			if (!item.isEmpty() && (!slot.isHand() || item.getType().getEquipmentSlot().isHand())) items.add(item);
		}
		return items;
	}

	@Override
	public double healthLeft(LivingEntity mob) {
		return mob.getHealth() / mob.getAttribute(Attribute.MAX_HEALTH).getValue();
	}

	@Override
	public void setSkin(Mannequin mannequin, String player) {
		mannequin.setProfile(ResolvableProfile.resolvableProfile().name(player).build());
	}

	@Override
	public void saveBlocks(String name, Location corner, int sizeX, int sizeY, int sizeZ) {
		Structure blocks = Bukkit.getStructureManager().createStructure();
		blocks.fill(corner, new BlockVector(sizeX, sizeY, sizeZ), false);
		Path file = blocksFile(name);
		try {
			Files.createDirectories(file.getParent());
			Bukkit.getStructureManager().saveStructure(file.toFile(), blocks);
		} catch (IOException e) {
			throw new UncheckedIOException("Can't save the blocks: " + e.getMessage(), e);
		}
	}

	@Override
	public BlockVector restoreBlocks(String name, Location corner) {
		Structure blocks = savedBlocks(name);
		blocks.place(corner, false, StructureRotation.NONE, Mirror.NONE, 0, 1, new Random());
		return blocks.getSize();
	}

	@Override
	public ThingCallback<Spot> building(String name) {
		return new Building(name, savedBlocks(name))::place;
	}

	private Structure savedBlocks(String name) {
		Path file = blocksFile(name);
		if (Files.notExists(file)) throw new IllegalStateException("No blocks are saved as \"" + name + "\" yet. Do that first with area.save(\"" + name + "\").");
		try {
			return Bukkit.getStructureManager().loadStructure(file.toFile());
		} catch (IOException e) {
			throw new UncheckedIOException("Can't read the blocks: " + e.getMessage(), e);
		}
	}

	private Path blocksFile(String name) {
		if (!name.matches("[\\w-]+")) {
			throw new IllegalArgumentException("'" + name + "' can't be the name of a file. Use letters, numbers, - and _.");
		}
		return plugin.getDataPath().resolve("areas").resolve(name + ".nbt");
	}

	@Override
	public List<ItemStack> itemsIn(ItemStack item) {
		BundleContents bundle = item.getData(DataComponentTypes.BUNDLE_CONTENTS);
		ItemContainerContents box = item.getData(DataComponentTypes.CONTAINER);
		return Stream.concat(bundle == null ? Stream.empty() : bundle.contents().stream(), box == null ? Stream.empty() : box.contents().stream())
				.filter(inside -> !inside.isEmpty()).toList();
	}

	@Override
	public Merchant openTrades(Player player, Component title, List<MerchantRecipe> trades) {
		Merchant merchant = Bukkit.createMerchant();
		merchant.setRecipes(trades);
		InventoryView view = MenuType.MERCHANT.builder().merchant(merchant).checkReachable(false).title(title).build(player);
		view.open();
		return view.getTopInventory().equals(player.getOpenInventory().getTopInventory()) ? merchant : null;
	}

	@Override
	public Inventory createInventory(InventoryHolder holder, int size, Component title) {
		return Bukkit.createInventory(holder, size, title);
	}

	@Override
	public Board createBoard(Player player) {
		return new BukkitBoard(player, serverBoard);
	}

	@Override
	public void showNameTag(Player player, NameTag tag) {
		serverBoard.showTag(player, tag);
	}

	@Override
	public Supplier<ProfileProperty> skin(String name) {
		PlayerProfile profile = Bukkit.createProfile(name);
		return () -> {
			// Also when this server itself doesn't ask Minecraft's servers who someone is.
			profile.complete(true, true);
			return skinOf(profile);
		};
	}

	@Override
	public boolean hasPutAway(Player player) {
		return PlayerThings.arePutAway(player);
	}

	@Override
	public void putAway(Player player) {
		PlayerThings.putAway(player);
	}

	@Override
	public void clearThings(Player player) {
		PlayerThings.clear(player);
	}

	@Override
	public void clearForPrizes(Player player) {
		PlayerThings.clearForPrizes(player);
	}

	@Override
	public void giveBack(Player player) {
		PlayerThings.giveBack(player);
	}

	private static ProfileProperty skinOf(PlayerProfile profile) {
		return profile.getProperties().stream().filter(property -> property.getName().equals("textures")).findFirst().orElse(null);
	}

	@Override
	public void showSkin(Player player, ProfileProperty skin) {
		PlayerProfile profile = player.getPlayerProfile();
		ProfileProperty own = ownSkins.computeIfAbsent(player, _ -> Optional.ofNullable(skinOf(profile))).orElse(null);
		if (skin == null) ownSkins.remove(player);
		profile.removeProperty("textures");
		if (skin != null || own != null) profile.setProperty(skin != null ? skin : own);
		player.setPlayerProfile(profile);
	}

	@Override
	public boolean sendToServer(Player player, String server) {
		if (!player.getListeningPluginChannels().contains(PROXY)) return false;
		if (!Bukkit.getMessenger().isOutgoingChannelRegistered(plugin, PROXY)) Bukkit.getMessenger().registerOutgoingPluginChannel(plugin, PROXY);
		ByteArrayDataOutput message = ByteStreams.newDataOutput();
		message.writeUTF("Connect");
		message.writeUTF(server);
		player.sendPluginMessage(plugin, PROXY, message.toByteArray());
		return true;
	}

	@Override
	public Runnable givePermissions(Player player, Map<String, Boolean> names) {
		PermissionAttachment attachment = player.addAttachment(plugin);
		names.forEach(attachment::setPermission);
		// They only see the commands that they can use.
		refreshCommands(Set.of(player));
		return () -> {
			attachment.remove();
			refreshCommands(Set.of(player));
		};
	}

	/** For the scoreboards of sidebars. */
	void updateBoards() {
		serverBoard.update();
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
