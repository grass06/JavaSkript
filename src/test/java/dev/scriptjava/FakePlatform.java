package dev.scriptjava;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.tree.CommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.argument.resolvers.ArgumentResolver;
import io.papermc.paper.math.Position;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.Biome;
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

	static final class FakeMap implements PictureMap {
		private final int id;
		byte[] pixels;
		boolean stopped;

		private FakeMap(int id) {
			this.id = id;
		}

		@Override
		public int id() {
			return id;
		}

		@Override
		public void show(byte[] pixels) {
			this.pixels = pixels;
		}

		@Override
		public ItemStack item(Component name) {
			return new FakeItem("map " + id + (name == null ? "" : " " + FakeSender.plain(name)));
		}

		@Override
		public void stop() {
			stopped = true;
		}
	}

	static final class KnownCommands extends LinkedHashMap<String, CommandNode<CommandSourceStack>> implements CommandNames.Known {
		@Override
		public CommandNode<CommandSourceStack> get(String name) {
			return super.get(name);
		}

		@Override
		public void put(CommandNode<CommandSourceStack> command) {
			put(command.getName(), command);
		}

		@Override
		public void remove(String name) {
			super.remove(name);
		}
	}

	final Map<Player, FakeBoard> boards = new HashMap<>();
	/** Like "[Admin] |red| *", with the color of the name in the middle. */
	final Map<Player, String> nameTags = new HashMap<>();
	/** Whose skin they have. */
	final Map<Player, String> skins = new HashMap<>();
	/** Who has a skin. */
	final Set<String> skinNames = new HashSet<>();
	/** What players have, when it isn't "everything" any more, and what's put away. */
	final Map<Player, String> things = new HashMap<>();
	final Map<Player, String> putAway = new HashMap<>();
	private final Set<Player> withPrizes = new HashSet<>();
	/** Who came through a proxy, and where they went. Null when they're still here. */
	final Map<Player, String> onNetwork = new HashMap<>();
	/** What scripts gave them, each on its own. */
	final Map<Player, List<Map<String, Boolean>>> permissions = new HashMap<>();
	final List<Listening> listeners = new ArrayList<>();
	final List<CommandTree> commands = new ArrayList<>();
	private final KnownCommands known = new KnownCommands();
	private final CommandNames commandNames = new CommandNames(known);
	/** What selectors find, like "@e". */
	final Map<String, List<? extends Entity>> selectors = new HashMap<>();
	final List<FakeTask> tasks = new ArrayList<>();
	final List<Log> logs = new ArrayList<>();
	final List<String> adminMessages = new ArrayList<>();
	final List<Player> online = new ArrayList<>();
	/** Who players traded with, in this order. */
	final List<Merchant> merchants = new ArrayList<>();
	/** Who was here before. */
	final List<OfflinePlayer> gone = new ArrayList<>();
	final List<String> worlds = new ArrayList<>();
	/** Set it for tests that write something into the main world. */
	Path levelFolder;
	/** Has the folders of the plugin. Set it for tests that read files. */
	Path folder;
	/** All maps for pictures, in the order they were asked for. */
	final List<FakeMap> maps = new ArrayList<>();
	private int newestMap;
	/** What's in Minecraft itself, by path. */
	final Map<String, String> gameFiles = new HashMap<>();
	/** The ones that the server knows, next to those of Minecraft. */
	final Map<NamespacedKey, Biome> biomes = new HashMap<>();
	long startMillis;
	int biomeSize = 4;
	final List<String> items = new ArrayList<>();
	final List<ScriptRecipe> recipes = new ArrayList<>();
	/** Everything that was ever spawned. */
	final List<FakeEntity> spawned = new ArrayList<>();
	/** Whether the world is loaded where something spawns. */
	boolean isLoaded = true;
	/** Boxes of blocks that were saved, like "arena 1 2 3 4x5x6". */
	final List<String> savedBlocks = new ArrayList<>();
	/** What players have on their screens. */
	final Map<Player, Form> forms = new HashMap<>();
	final Map<Player, CodeWindow> windows = new HashMap<>();
	int refreshes;
	/** When set, async work waits for {@link #finishAsync}. */
	boolean deferAsync;
	/** When set, new tasks are an error, like when the plugin is turned off at that very moment. */
	boolean refuseTasks;
	private final Deque<Runnable> waiting = new ArrayDeque<>();
	/** What other threads want the main one to do in the next tick. */
	final Queue<Runnable> fromOutside = new ConcurrentLinkedQueue<>();
	/** The one of the test, and the ones it waits for. */
	private final Set<Thread> mainThreads = ConcurrentHashMap.newKeySet();
	private long now;

	FakePlatform() {
		mainThreads.add(Thread.currentThread());
	}

	void fire(Event event) {
		List.copyOf(listeners).stream()
				.filter(listening -> listening.type.isInstance(event))
				.sorted(Comparator.comparing(Listening::priority))
				.forEach(listening -> listening.handler.accept(event));
	}

	void tick(int ticks) {
		for (int i = 0; i < ticks; i++) {
			now++;
			for (Runnable next = fromOutside.poll(); next != null; next = fromOutside.poll()) next.run();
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

	/** Null when no script has a command with this name. */
	CommandTree command(String name) {
		return commands.stream().filter(command -> command.name.equals(name)).findFirst().orElse(null);
	}

	/** Does what the server does when someone uses a command. */
	void type(String line, FakeSender who) {
		type(line, who.source());
	}

	void type(String line, FakeSender.Source source) {
		try {
			dispatcher().execute(line, source);
		} catch (CommandSyntaxException error) {
			String text = error.getRawMessage().getString();
			if (error.getContext() != null) {
				Component help = commandNames.help(line, source);
				text = help != null ? Script.plain(help) : text + "\n" + error.getContext();
			}
			source.getSender().sendMessage(Component.text(text, NamedTextColor.RED));
		}
	}

	/** Whether another plugin can run this. When not, it gets an exception. */
	boolean accepts(String line, FakeSender who) {
		return !dispatcher().parse(line, who.source()).getReader().canRead();
	}

	/** What the server suggests. The game of a player knows some things without asking, and those aren't in here. */
	List<String> suggest(String line, FakeSender who) {
		CommandDispatcher<CommandSourceStack> dispatcher = dispatcher();
		return dispatcher.getCompletionSuggestions(dispatcher.parse(line, who.source())).join().getList().stream()
				.map(Suggestion::getText).toList();
	}

	private CommandDispatcher<CommandSourceStack> dispatcher() {
		CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
		known.values().forEach(dispatcher.getRoot()::addChild);
		return dispatcher;
	}

	static World fakeWorld(String name) {
		return new FakeWorld(name).world();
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
	public void registerCommand(CommandTree command) {
		commands.add(command);
		commandNames.take(command);
	}

	@Override
	public void unregisterCommand(CommandTree command) {
		commands.remove(command);
		commandNames.giveBack(command);
	}

	@Override
	public Runnable addRecipe(String script, ScriptRecipe recipe) {
		recipes.add(recipe);
		return () -> recipes.remove(recipe);
	}

	@Override
	public ArgumentType<?> minecraftType(MinecraftType type) {
		return switch (type) {
			case PLAYER, PLAYERS, ENTITY, ENTITIES -> (ArgumentType<ArgumentResolver<?>>) typed -> {
				List<? extends Entity> found = selectors.getOrDefault(readWord(typed), List.of());
				return (ArgumentResolver<List<? extends Entity>>) source -> found;
			};
			case LOCATION -> (ArgumentType<ArgumentResolver<?>>) typed -> {
				double x = typed.readDouble();
				typed.expect(' ');
				double y = typed.readDouble();
				typed.expect(' ');
				Position position = Position.fine(x, y, typed.readDouble());
				return (ArgumentResolver<Position>) source -> position;
			};
			case ITEM, WORD -> StringArgumentType.word();
		};
	}

	private static String readWord(StringReader typed) {
		int start = typed.getCursor();
		while (typed.canRead() && typed.peek() != ' ') typed.skip();
		return typed.getString().substring(start, typed.getCursor());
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
		if (isMainThread()) body.run();
		else fromOutside.add(body);
	}

	@Override
	public boolean isMainThread() {
		return mainThreads.contains(Thread.currentThread());
	}

	@Override
	public void runBeside(Runnable body) {
		Thread thread = new Thread(body);
		thread.setDaemon(true);
		mainThreads.add(thread);
		thread.start();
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
	public OfflinePlayer knownPlayer(String name) {
		return Stream.concat(online.stream(), gone.stream()).filter(player -> player.getName().equalsIgnoreCase(name)).findFirst().orElse(null);
	}

	@Override
	public List<String> worldNames() {
		return List.copyOf(worlds);
	}

	@Override
	public World world(String name) {
		return fakeWorld(name);
	}

	@Override
	public Path levelFolder() {
		return levelFolder;
	}

	@Override
	public Path folder(String name) {
		return folder.resolve(name);
	}

	/** New ones get 1, 2, 3, ... */
	@Override
	public PictureMap pictureMap(Integer id) {
		FakeMap map = new FakeMap(id != null ? id : ++newestMap);
		maps.add(map);
		return map;
	}

	@Override
	public String gameFile(String path) {
		return gameFiles.get(path);
	}

	@Override
	public long startMillis() {
		return startMillis;
	}

	@Override
	public Biome biome(NamespacedKey key) {
		return biomes.get(key);
	}

	@Override
	public int biomeSize() {
		return biomeSize;
	}

	@Override
	public List<String> itemNames() {
		return List.copyOf(items);
	}

	@Override
	public ItemStack item(Material type, String name, String... lore) {
		return new FakeItem((type + " " + String.join(" ", name, String.join(" ", lore))).strip());
	}

	@Override
	public void makeWearable(ItemStack item, EquipmentSlot slot) {
		((FakeItem) item).slot = slot;
	}

	@Override
	public boolean setArmor(ItemStack item, NamespacedKey look) {
		((FakeItem) item).armor = look;
		return ((FakeItem) item).slot != null;
	}

	@Override
	public void showForm(Player player, Form form) {
		forms.put(player, form);
	}

	@Override
	public void showCode(Player player, CodeWindow window) {
		windows.put(player, window);
	}

	@Override
	public void closeForm(Player player) {
		forms.remove(player);
		windows.remove(player);
	}

	@Override
	public boolean isLoaded(Location place) {
		return isLoaded;
	}

	@Override
	public <E extends Entity> E spawn(Location place, Class<E> type, Consumer<? super E> prepare) {
		FakeEntity entity = new FakeEntity(type, place);
		prepare.accept(type.cast(entity.entity()));
		spawned.add(entity);
		return type.cast(entity.entity());
	}

	@Override
	public <E extends LivingEntity> E spawnMob(Location place, Class<E> type, Consumer<? super E> prepare) {
		E mob = spawn(place, type, prepare);
		fire(new EntityAddToWorldEvent(mob, place.getWorld()));
		return mob;
	}

	@Override
	public <E extends Entity> List<E> entities(Class<E> type) {
		return spawned.stream().filter(entity -> entity.there).map(FakeEntity::entity).filter(type::isInstance).map(type::cast).toList();
	}

	@Override
	public void strengthen(LivingEntity mob, double health, double speed, double size) {
		FakeEntity entity = (FakeEntity) Proxy.getInvocationHandler(mob);
		if (health > 0) {
			entity.health = health;
			entity.mostHealth = health;
		}
		entity.changes.put("strength", health + " health, speed " + speed + ", size " + size);
	}

	@Override
	public List<ItemStack> itemsInUse(Player player) {
		FakeSender fake = (FakeSender) Proxy.getInvocationHandler(player);
		List<ItemStack> items = new ArrayList<>(fake.armor);
		for (ItemStack item : new ItemStack[] {fake.hand, fake.otherHand}) if (item != null) items.add(item);
		return items;
	}

	@Override
	public double healthLeft(LivingEntity mob) {
		FakeEntity entity = (FakeEntity) Proxy.getInvocationHandler(mob);
		return entity.health / entity.mostHealth;
	}

	@Override
	public void setSkin(Mannequin mannequin, String player) {
		((FakeEntity) Proxy.getInvocationHandler(mannequin)).changes.put("skin", player);
	}

	@Override
	public void saveBlocks(String name, Location corner, int sizeX, int sizeY, int sizeZ) {
		savedBlocks.add(name + " " + corner.getBlockX() + " " + corner.getBlockY() + " " + corner.getBlockZ() + " " + sizeX + "x" + sizeY + "x" + sizeZ);
	}

	@Override
	public BlockVector restoreBlocks(String name, Location corner) {
		String[] size = savedBlocks.stream().filter(saved -> saved.startsWith(name + " ")).findFirst().orElseThrow().split(" ")[4].split("x");
		savedBlocks.add("back " + name + " " + corner.getBlockX() + " " + corner.getBlockY() + " " + corner.getBlockZ());
		return new BlockVector(Integer.parseInt(size[0]), Integer.parseInt(size[1]), Integer.parseInt(size[2]));
	}

	@Override
	public ThingCallback<Spot> building(String name) {
		if (savedBlocks.stream().noneMatch(saved -> saved.startsWith(name + " "))) throw new IllegalStateException("No blocks are saved as \"" + name + "\" yet.");
		return _ -> {};
	}

	@Override
	public List<ItemStack> itemsIn(ItemStack item) {
		return ((FakeItem) item).inside;
	}

	@Override
	public Merchant openTrades(Player player, Component title, List<MerchantRecipe> trades) {
		if (player.openInventory(createInventory(null, 3, title)) == null) return null;
		Merchant merchant = (Merchant) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Merchant.class}, (proxy, method, args) ->
				switch (method.getName()) {
					case "getRecipes" -> trades;
					case "equals" -> proxy == args[0];
					case "hashCode" -> System.identityHashCode(proxy);
					default -> throw new UnsupportedOperationException(method.toString());
				});
		merchants.add(merchant);
		return merchant;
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
	public void showNameTag(Player player, NameTag tag) {
		if (tag == null) nameTags.remove(player);
		else nameTags.put(player, tag.hidden() ? "hidden" : FakeSender.plain(tag.before()) + "|" + tag.color() + "|" + FakeSender.plain(tag.after()));
	}

	@Override
	public Supplier<ProfileProperty> skin(String name) {
		return () -> skinNames.contains(name) ? new ProfileProperty("textures", name) : null;
	}

	@Override
	public void showSkin(Player player, ProfileProperty skin) {
		if (skin == null) skins.remove(player);
		else skins.put(player, skin.getValue());
	}

	@Override
	public boolean hasPutAway(Player player) {
		return putAway.containsKey(player);
	}

	@Override
	public void putAway(Player player) {
		putAway.put(player, things.getOrDefault(player, "everything"));
	}

	@Override
	public void clearThings(Player player) {
		things.put(player, "nothing");
	}

	@Override
	public void clearForPrizes(Player player) {
		if (!putAway.containsKey(player)) throw new IllegalStateException("Nothing is put away");
		clearThings(player);
		withPrizes.add(player);
	}

	@Override
	public void giveBack(Player player) {
		String now = things.get(player);
		boolean hasPrizes = withPrizes.remove(player) && !now.equals("nothing");
		things.put(player, putAway.remove(player) + (hasPrizes ? " and " + now : ""));
	}

	@Override
	public boolean sendToServer(Player player, String server) {
		if (!onNetwork.containsKey(player)) return false;
		onNetwork.put(player, server);
		return true;
	}

	@Override
	public Runnable givePermissions(Player player, Map<String, Boolean> names) {
		permissions.computeIfAbsent(player, _ -> new ArrayList<>()).add(names);
		return () -> {
			permissions.get(player).remove(names);
			if (permissions.get(player).isEmpty()) permissions.remove(player);
		};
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
