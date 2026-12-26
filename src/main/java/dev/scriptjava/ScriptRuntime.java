package dev.scriptjava;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import dev.scriptjava.internal.ScriptClassLoader;
import dev.scriptjava.internal.StackLines;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.net.http.HttpRequest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PrimitiveIterator;
import java.util.Queue;
import java.util.SequencedMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.stream.IntStream;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

/** Runs one version of a script, and takes away everything it registered when that version has to go. */
final class ScriptRuntime {
	/** For the script whose constructor is running: it has no parameters, so this is how it finds its runtime. */
	private static final ThreadLocal<ScriptRuntime> CREATING = new ThreadLocal<>();
	/** The tasks that scripts start. */
	private static final Set<String> OWN_TASKS = Set.of("later", "every", "repeat", "everyDay", "async", "sync", "fetch");

	private static final long PROXY_TICKS = 10;
	private static final int PROXY_TRIES = 6;

	private final String name;
	private final String fileName;
	private final Platform platform;
	private final ErrorReporter reporter;
	private final ScriptClassLoader loader;
	private final ScriptSettings settings;

	private final Listener listener = new Listener() {};
	private final Usage usage = new Usage(System::nanoTime);
	/** What the script itself listens to, for /script info. */
	private final Set<String> events = new TreeSet<>();
	/** By name, in the order they were registered. */
	private final SequencedMap<String, CommandTree> commands = new LinkedHashMap<>();
	private final Queue<ScriptCommand> newCommands = new ConcurrentLinkedQueue<>();
	private final Queue<ScriptRecipe> newRecipes = new ConcurrentLinkedQueue<>();
	private int recipes;
	/** The ones that still have to run. Scripts can also start and stop them from async code, so hold its lock. */
	private final Set<RunningTask> tasks = new HashSet<>();
	/** Code that can wait, and that still runs. */
	private final Set<Steps> steps = new LinkedHashSet<>();
	/** Takes away what's on the screens of players and in the world. The last one goes first. */
	private final List<Runnable> cleanups = new ArrayList<>();
	private boolean hasMenus;
	private boolean hasItems;
	private boolean hasEnchants;
	private boolean hasBiomes;
	private boolean hasQuestions;
	private boolean hasStanding;
	private boolean hasForms;
	private boolean hasSteps;
	/** Who has a form of this script on the screen. When someone closes one with Escape, nobody tells the server. */
	private final Set<Player> formViewers = new HashSet<>();
	/** Null until they're used. */
	private Sidebars sidebars;
	private BossBars bossBars;
	private TabLists tabLists;
	private NameTags nameTags;
	private Skins skins;
	private PutAway putAway;
	private final List<Game> games = new ArrayList<>();
	private Permissions permissions;
	private Areas areas;
	private Storages storages;
	private TradeWindows tradeWindows;
	private ScriptEntities entities;
	private Pictures pictures;
	private ScriptMobs mobs;
	/** Null until its load() is done. */
	private volatile Script script;
	private long loadedAt;
	private volatile boolean closed;

	ScriptRuntime(String name, String fileName, Platform platform, ErrorReporter reporter, ScriptClassLoader loader,
			ScriptSettings settings) {
		this.name = name;
		this.fileName = fileName;
		this.platform = platform;
		this.reporter = reporter;
		this.loader = loader;
		this.settings = settings;
	}

	static ScriptRuntime forNewScript() {
		ScriptRuntime runtime = CREATING.get();
		CREATING.remove();
		if (runtime == null) {
			throw new IllegalStateException(
					"Scripts are started by script.java, not with new. Put this one in its own file in the scripts folder.");
		}
		return runtime;
	}

	/**
	 * Creates the script and runs its load(). If that fails, nothing the script registered stays.
	 *
	 * @throws Throwable whatever the script threw
	 */
	Script start(Class<? extends Script> type) throws Throwable {
		try {
			Script created = create(type);
			created.load();
			script = created;
			registerCommands();
			registerRecipes();
			saveBiomes();
			saveSettings();
			loadedAt = platform.currentMillis();
			return created;
		} catch (Throwable error) {
			close();
			throw error;
		}
	}

	private Script create(Class<? extends Script> type) throws Throwable {
		Constructor<? extends Script> constructor;
		try {
			constructor = type.getDeclaredConstructor();
		} catch (NoSuchMethodException e) {
			throw new IllegalStateException(type.getSimpleName() + " needs a constructor without parameters.");
		}
		constructor.setAccessible(true);
		CREATING.set(this);
		try {
			return constructor.newInstance();
		} catch (InvocationTargetException e) {
			throw e.getCause();
		} finally {
			CREATING.remove();
		}
	}

	/** Runs the script's unload() if it was loaded, and removes everything it registered. */
	void close() {
		if (closed) return;
		if (script != null) run("unload", script::unload);
		games.forEach(game -> run("game", game::end));
		synchronized (tasks) {
			closed = true;
			List.copyOf(tasks).forEach(Task::cancel);
		}
		List.copyOf(steps).forEach(Steps::cancel);
		cleanups.reversed().forEach(this::cleanUp);
		cleanups.clear();
		Placeholders.removeAll(this);
		platform.stopListening(listener);
		if (commands.isEmpty()) return;
		// The other way around, so that a name that was taken twice goes back to its first owner.
		commands.reversed().values().forEach(platform::unregisterCommand);
		commands.clear();
		platform.refreshCommands();
	}

	/** When something can't be taken away, the rest still has to go. */
	private void cleanUp(Runnable code) {
		try {
			code.run();
		} catch (RuntimeException e) {
			platform.log(Level.WARNING, "Can't clean up everything of " + name, e);
		}
	}

	boolean isRunning() {
		return !closed;
	}

	/** @return whether the code ran without an error */
	boolean run(String where, TaskCallback code) {
		if (!platform.isMainThread()) return runUnmeasured(where, code);
		boolean[] worked = {false};
		usage.measure(where, () -> worked[0] = runUnmeasured(where, code));
		return worked[0];
	}

	/** For code that doesn't use the server's time, or that waits in between. */
	boolean runUnmeasured(String where, TaskCallback code) {
		if (closed) return false;
		Steps around = Steps.enter(null);
		try {
			code.run();
			return true;
		} catch (Throwable error) {
			report(where, error);
			return false;
		} finally {
			Steps.enter(around);
		}
	}

	Usage usage() {
		return usage;
	}

	/** For errors in code that something else runs. It also works when the script is gone, and on all threads. */
	void report(String where, Throwable error) {
		reporter.runtimeError(fileName, StackLines.place(error, fileName, loader), where, error);
	}

	/** For the script itself. */
	<E extends Event> void on(Class<E> type, EventPriority priority, EventCallback<? super E> code) {
		listen(type, priority, code);
		events.add(type.getSimpleName());
	}

	<E extends Event> void listen(Class<E> type, EventPriority priority, EventCallback<? super E> code) {
		if (closed) return;
		platform.listen(listener, type, priority, event -> run(type.getSimpleName(), () -> code.run(event)));
	}

	/** The command exists as soon as load() is done. After load() it's there in the next tick. */
	ScriptCommand add(ScriptCommand command) {
		newCommands.add(command);
		// The options are set after this returns. In load() there's time for that, after it one tick is enough.
		if (script != null) later("command", 1, this::registerCommands);
		return command;
	}

	private void registerCommands() {
		if (newCommands.isEmpty()) return;
		Map<String, List<RunningCommand>> byName = new LinkedHashMap<>();
		for (ScriptCommand options = newCommands.poll(); options != null; options = newCommands.poll()) {
			byName.computeIfAbsent(options.name, _ -> new ArrayList<>()).add(new RunningCommand(options, this));
		}
		byName.forEach((name, added) -> {
			CommandTree before = commands.remove(name);
			if (before != null) {
				platform.unregisterCommand(before);
				added.addAll(0, before.commands);
			}
			CommandTree command = new CommandTree(name, added, platform);
			platform.registerCommand(command);
			commands.put(name, command);
		});
		platform.refreshCommands();
	}

	/** Like a command: its letters are explained after this returns. */
	ScriptRecipe add(ScriptRecipe recipe) {
		newRecipes.add(recipe);
		if (script != null) later("recipe", 1, this::registerRecipes);
		return recipe;
	}

	private void registerRecipes() {
		for (ScriptRecipe recipe = newRecipes.poll(); recipe != null; recipe = newRecipes.poll()) {
			recipe.check();
			try {
				cleanups.add(platform.addRecipe(name, recipe));
				recipes++;
			} catch (RuntimeException e) {
				throw recipe.mistake("This recipe doesn't work: " + e.getMessage());
			}
		}
	}

	<T> T setting(String name, T usual, String... comment) {
		T value = settings.get(name, usual, comment);
		// Until load() is done there can come more.
		if (script != null) saveSettings();
		return value;
	}

	private void saveSettings() {
		try {
			settings.save();
		} catch (IOException e) {
			platform.log(Level.WARNING, "Can't write the settings of " + name + ": " + e, null);
		}
	}

	ScriptSettings settings() {
		return settings;
	}

	Task later(String where, long delay, TaskCallback code) {
		return track(where, task -> platform.runLater(Math.max(0, delay), () -> finish(task, code)));
	}

	Task every(String where, long period, TimerCallback code) {
		long ticks = Math.max(1, period);
		return track(where, task -> platform.runTimer(ticks, ticks, () -> run(where, () -> code.run(task))));
	}

	Task repeat(int times, long pause, RepeatTimerCallback code) {
		PrimitiveIterator.OfInt numbers = IntStream.range(0, times).iterator();
		Task repeating = track("repeat", task -> platform.runTimer(0, Math.max(1, pause), () -> {
			int i = numbers.nextInt();
			run("repeat", () -> code.run(i, task));
			if (!numbers.hasNext()) task.cancel();
		}));
		if (times <= 0) repeating.cancel();
		return repeating;
	}

	/** @param player the steps stop when they leave, null for nobody */
	Task steps(Player player, TaskCallback code) {
		Steps added = new Steps(this, player, code);
		if (closed) {
			added.cancel();
		} else if (platform.isMainThread()) {
			start(added);
		} else {
			later("steps", 0, () -> start(added));
		}
		return added;
	}

	private void start(Steps added) {
		if (!hasSteps) {
			hasSteps = true;
			onQuit(player -> List.copyOf(steps).forEach(each -> each.playerLeft(player)));
		}
		steps.add(added);
		added.start();
	}

	void ended(Steps old) {
		steps.remove(old);
	}

	/** The variables know when it ran, so that a day isn't left out when the server is off at that time. */
	Task everyDay(String time, TaskCallback code) {
		DailyTime daily = DailyTime.of(time);
		String lastTime = "everyday." + name + "." + daily;
		if (!(Script.vars.get(lastTime) instanceof Number)) Script.vars.set(lastTime, platform.currentMillis());
		long[] next = {daily.firstAfter(Script.vars.getLong(lastTime))};
		return track("everyDay", task -> platform.runTimer(1, 20, () -> {
			long now = platform.currentMillis();
			if (now < next[0]) return;
			next[0] = daily.firstAfter(now);
			Script.vars.set(lastTime, now);
			run("everyDay", code);
		}));
	}

	Menu menu(String title, int rows) {
		if (!hasMenus) {
			hasMenus = true;
			cleanups.add(() -> {
				for (Player player : platform.players()) {
					if (Menu.pageOf(player.getOpenInventory().getTopInventory(), this) != null) player.closeInventory();
				}
			});
			listen(InventoryClickEvent.class, EventPriority.LOWEST, event -> {
				Menu.Page page = Menu.pageOf(event.getInventory(), this);
				if (page == null) return;
				event.setCancelled(true);
				page.clicked((Player) event.getWhoClicked(), event.getRawSlot(), event.getClick());
			});
			listen(InventoryDragEvent.class, EventPriority.LOWEST, event -> {
				if (Menu.pageOf(event.getInventory(), this) != null) event.setCancelled(true);
			});
			listen(InventoryCloseEvent.class, EventPriority.MONITOR, event -> {
				Menu.Page page = Menu.pageOf(event.getInventory(), this);
				if (page != null) page.closed((Player) event.getPlayer(), event.getReason());
			});
		}
		return new Menu(this, platform, title, rows);
	}

	private Storages storages() {
		if (storages == null) {
			storages = new Storages(this);
			cleanups.add(storages::closeAll);
		}
		return storages;
	}

	Storage storage(String name, String title, int rows) {
		return new Storage(storages(), name, Script.text(title), rows);
	}

	void askForItems(Player player, String title, int rows, ThingCallback<List<ItemStack>> code) {
		storages().ask(player, Script.text(title), rows, code);
	}

	/** Waits until the player closed the chest, in the middle of steps. */
	List<ItemStack> askForItems(Player player, String title, int rows) {
		Steps waiting = Steps.current("askForItems without items ->", "");
		List<List<ItemStack>> answer = new ArrayList<>();
		askForItems(player, title, rows, items -> {
			if (waiting.isCancelled()) player.give(items);
			answer.add(items);
			waiting.goOn();
		});
		waiting.waitForAnswer(player, Long.MAX_VALUE, () -> !answer.isEmpty());
		return answer.getFirst();
	}

	TradeWindows tradeWindows() {
		if (tradeWindows == null) {
			tradeWindows = new TradeWindows(this);
			cleanups.add(tradeWindows::closeAll);
		}
		return tradeWindows;
	}

	ScriptItem customItem(String name, ItemStack item) {
		ScriptItem custom = new ScriptItem(this, name, item);
		if (closed) return custom;
		if (!hasItems) {
			hasItems = true;
			new ScriptItems(this);
			cleanups.add(() -> ScriptItem.ALL.removeAll(this));
		}
		ScriptItem.ALL.add(this, custom.name, custom);
		return custom;
	}

	ScriptEnchant customEnchant(String name, String title, int levels) {
		ScriptEnchant custom = new ScriptEnchant(this, name, title, levels);
		if (closed) return custom;
		if (!hasEnchants) {
			hasEnchants = true;
			new ScriptEnchants(this);
			cleanups.add(() -> ScriptEnchant.ALL.removeAll(this));
		}
		ScriptEnchant.ALL.add(this, custom.name, custom);
		return custom;
	}

	/** The file for it is written as soon as load() is done, or in the next tick. */
	ScriptBiome customBiome(String name) {
		ScriptBiome custom = new ScriptBiome(this, name);
		ScriptBiome other = ScriptBiome.ALL.named(custom.name);
		if (other != null && !other.isFrom(this)) {
			throw new IllegalStateException("Another script already has a biome with the name '" + custom.name + "'. Take another name for this one.");
		}
		if (closed) return custom;
		if (!hasBiomes) {
			hasBiomes = true;
			cleanups.add(() -> ScriptBiome.ALL.removeAll(this));
		}
		ScriptBiome.ALL.add(this, custom.name, custom);
		if (script != null) later("biome", 1, this::saveBiomes);
		return custom;
	}

	private void saveBiomes() {
		for (String biome : ScriptBiome.ALL.names(this)) {
			ScriptBiome custom = ScriptBiome.ALL.named(biome);
			boolean isNew = save(custom);
			if (!custom.isReady()) log("The server needs a restart before it knows the biome '" + biome + "'.");
			else if (isNew) log("The biome '" + biome + "' looks different after the next restart.");
		}
	}

	private boolean save(ScriptBiome biome) {
		try {
			return biome.save();
		} catch (IOException e) {
			platform.log(Level.WARNING, "Can't write the biome " + biome.name + " of " + name + ": " + e, null);
			return false;
		}
	}

	/**
	 * When the server doesn't know this biome. It also writes the other ones that are there by now, so that one restart is
	 * enough for all of them.
	 */
	IllegalStateException biomeMissing(ScriptBiome biome) {
		if (biome.wasThereAtStart()) {
			return new IllegalStateException("The server didn't load the biome '" + biome.name + "' when it started. Is its data pack turned off? "
					+ "Use /datapack enable \"file/" + Marks.NAMESPACE + "\", and restart the server.");
		}
		ScriptBiome.ALL.names(this).stream().map(ScriptBiome.ALL::named).forEach(this::save);
		return new IllegalStateException("The server needs a restart before it knows the biome '" + biome.name + "'. After that, this works.");
	}

	void ask(Player player, Component question, TextCallback code) {
		if (closed) return;
		if (!hasQuestions) {
			hasQuestions = true;
			cleanups.add(() -> Questions.removeAll(this));
			onQuit(Questions::remove);
			listen(AsyncChatEvent.class, EventPriority.LOWEST, event -> {
				TextCallback answered = Questions.take(event.getPlayer(), this, platform.currentMillis());
				if (answered == null) return;
				event.setCancelled(true);
				String answer = Script.plain(event.message());
				// Chat isn't on the main thread.
				later("ask", 0, () -> answered.run(answer));
			});
		}
		player.sendMessage(question);
		Questions.add(player, this, platform.currentMillis(), code);
	}

	/** Waits for the answer, in the middle of steps. */
	String ask(Player player, Component question) {
		Steps waiting = Steps.current("ask without an answer ->", "");
		String[] answer = {null};
		ask(player, question, text -> {
			answer[0] = text;
			waiting.goOn();
		});
		waiting.waitForAnswer(player, Questions.TICKS, () -> answer[0] != null);
		return answer[0];
	}

	/** Waits for the answer, in the middle of steps. */
	boolean confirm(Player player, String question) {
		Steps waiting = Steps.current("confirm without a player ->", "");
		Boolean[] answer = {null};
		confirm(player, question, _ -> {
			answer[0] = true;
			waiting.goOn();
		}, _ -> {
			answer[0] = false;
			waiting.goOn();
		});
		waiting.waitForAnswer(player, Long.MAX_VALUE, () -> answer[0] != null);
		return answer[0];
	}

	void confirm(Player player, String question, PlayerCallback yes, PlayerCallback no) {
		Form form = form(question).button("<green><lang:gui.yes>", yes).button("<red><lang:gui.no>", no);
		form.escapePressesLast = true;
		form.open(player);
	}

	void standStill(Player player, long time, PlayerCallback code) {
		start(new StandStill(this, player, time, code, null));
	}

	/** Waits until they did or didn't, in the middle of steps. */
	boolean standStill(Player player, long time) {
		Steps waiting = Steps.current("standStill without a player ->", "");
		Boolean[] answer = {null};
		StandStill standing = new StandStill(this, player, time, _ -> {
			answer[0] = true;
			waiting.goOn();
		}, () -> {
			answer[0] = false;
			waiting.goOn();
		});
		start(standing);
		try {
			waiting.waitForAnswer(player, Long.MAX_VALUE, () -> answer[0] != null);
			return answer[0];
		} finally {
			standing.end();
		}
	}

	private void start(StandStill standing) {
		if (!hasStanding && !closed) {
			hasStanding = true;
			cleanups.add(() -> StandStill.endAll(this));
			onQuit(StandStill::remove);
			listen(EntityDamageEvent.class, EventPriority.MONITOR, event -> {
				boolean hurts = !event.isCancelled() && event.getDamage() > 0;
				if (hurts && event.getEntity() instanceof Player player) StandStill.hurt(player, this);
			});
		}
		standing.start();
	}

	Form form(String title) {
		return new Form(this, title);
	}

	void showForm(Player player, Form form) {
		if (closed || !player.isOnline()) return;
		if (!hasForms) {
			hasForms = true;
			cleanups.add(() -> List.copyOf(formViewers).forEach(platform::closeForm));
			onQuit(formViewers::remove);
		}
		formViewers.add(player);
		platform.showForm(player, form);
	}

	void formDone(Player player, TaskCallback code) {
		later("form", 0, () -> {
			formViewers.remove(player);
			code.run();
		});
	}

	void sidebar(Player player, String title, List<String> lines) {
		if (closed) return;
		if (sidebars == null) {
			sidebars = new Sidebars(platform);
			cleanups.add(sidebars::hideAll);
			onQuit(sidebars::hide);
		}
		sidebars.show(player, title, lines);
	}

	void hideSidebar(Player player) {
		if (sidebars != null) sidebars.hide(player);
	}

	void bossBar(Player player, Component text, double progress, BossBar.Color color) {
		if (closed) return;
		if (bossBars == null) {
			bossBars = new BossBars();
			cleanups.add(bossBars::hideAll);
			onQuit(bossBars::hide);
		}
		bossBars.show(player, text, progress, color);
	}

	void hideBossBar(Player player) {
		if (bossBars != null) bossBars.hide(player);
	}

	void nameTag(Player player, String text) {
		if (closed) return;
		if (nameTags == null) {
			nameTags = new NameTags(platform);
			cleanups.add(nameTags::resetAll);
			onQuit(nameTags::reset);
		}
		nameTags.show(player, NameTag.of(player, text));
	}

	void resetNameTag(Player player) {
		if (nameTags != null) nameTags.reset(player);
	}

	void skin(Player player, String name) {
		if (closed) return;
		if (skins == null) {
			skins = new Skins(this);
			cleanups.add(skins::resetAll);
			onQuit(skins::forget);
		}
		skins.wear(player, name);
	}

	void resetSkin(Player player) {
		if (skins != null) skins.reset(player);
	}

	void putAway(Player player) {
		if (closed) return;
		if (putAway == null) {
			putAway = new PutAway(this);
			cleanups.add(putAway::giveBackAll);
		}
		putAway.putAway(player);
	}

	boolean giveBack(Player player) {
		return PutAway.giveBack(platform, player);
	}

	Game game(String name, int least, int most) {
		Game game = new Game(this, name, least, most);
		if (closed) return game;
		games.add(game);
		cleanups.add(game::forgetAll);
		onQuit(game::leave);
		listen(PlayerDeathEvent.class, EventPriority.MONITOR, event -> {
			if (!event.isCancelled()) game.died(event.getPlayer());
		});
		listen(PlayerPostRespawnEvent.class, EventPriority.MONITOR, event -> game.isBack(event.getPlayer()));
		listen(EntityDamageEvent.class, EventPriority.LOW, event -> {
			if (event.getEntity() instanceof Player victim && !game.canHurt(event.getDamageSource().getCausingEntity(), victim)) event.setCancelled(true);
		});
		listen(EntityPickupItemEvent.class, EventPriority.LOW, event -> {
			if (event.getEntity() instanceof Player player && game.isOverFor(player)) event.setCancelled(true);
		});
		listen(InventoryOpenEvent.class, EventPriority.LOW, event -> {
			// The menus of scripts aren't at a place, so a prize can still be chosen in one.
			boolean isChest = event.getInventory().getLocation() != null;
			if (isChest && event.getPlayer() instanceof Player player && game.isOverFor(player)) event.setCancelled(true);
		});
		return game;
	}

	void sendToServer(Player player, String server) {
		if (closed || !player.isOnline() || platform.sendToServer(player, server)) return;
		var error = new IllegalStateException("Can't send " + player.getName() + " to " + server + ", because they didn't come through a proxy"
				+ " like Velocity. Without one, there's player.transfer(\"play.example.com\", 25565).");
		// The proxy only says that it's there a moment after someone joined.
		int[] triesLeft = {PROXY_TRIES};
		every("sendToServer", PROXY_TICKS, timer -> {
			boolean isDone = !player.isOnline() || platform.sendToServer(player, server);
			if (isDone || --triesLeft[0] == 0) timer.cancel();
			if (!isDone && triesLeft[0] == 0) throw error;
		});
	}

	void permissions(Player player, Collection<String> names) {
		if (closed) return;
		if (permissions == null) {
			permissions = new Permissions(platform);
			cleanups.add(permissions::takeAllBack);
			onQuit(permissions::forget);
		}
		permissions.set(player, names);
	}

	void tabList(Player player, String header, String footer) {
		if (closed) return;
		if (tabLists == null) {
			tabLists = new TabLists();
			cleanups.add(tabLists::hideAll);
			onQuit(tabLists::hide);
		}
		tabLists.show(player, header, footer);
	}

	Areas areas() {
		if (areas == null) areas = new Areas(this, platform);
		return areas;
	}

	/** The NPCs, holograms and pictures. */
	ScriptEntities entities() {
		if (entities == null) {
			entities = new ScriptEntities(this);
			cleanups.add(entities::hideAll);
		}
		return entities;
	}

	<T extends ScriptEntity<T>> T add(T entity) {
		if (!closed) entities().add(entity);
		return entity;
	}

	Pictures pictures() {
		if (pictures == null) {
			pictures = new Pictures(this);
			cleanups.add(pictures::stop);
		}
		return pictures;
	}

	void hang(PictureFrame frame) {
		if (!closed) entities().hang(frame);
	}

	void takeDown(Picture picture) {
		if (entities != null) entities.takeDown(picture);
	}

	/** The ones that this script made up. */
	ScriptMobs mobs() {
		if (mobs == null) {
			mobs = new ScriptMobs(this);
			cleanups.add(() -> {
				mobs.hideBars();
				ScriptMob.ALL.removeAll(this);
			});
		}
		return mobs;
	}

	<T extends LivingEntity> ScriptMob<T> customMob(String name, Class<T> type, String title, Consumer<? super T> look) {
		ScriptMob<T> custom = new ScriptMob<>(this, name, type, title, look);
		if (closed) return custom;
		ScriptMob.ALL.add(this, custom.name, custom);
		mobs().find(custom);
		return custom;
	}

	/** For whoever leaves, after the script's own code for that. */
	void onQuit(Consumer<Player> code) {
		listen(PlayerQuitEvent.class, EventPriority.MONITOR, event -> code.accept(event.getPlayer()));
	}

	void placeholder(String name, boolean perPlayer, PlayerPlaceholderCallback code) {
		if (!closed) Placeholders.add(name, this, perPlayer, code);
	}

	Task async(String where, TaskCallback code) {
		return track(where, task -> platform.runAsync(() -> finish(task, code)));
	}

	<T> WebTask fetch(WebRequest request, Class<T> type, ThingCallback<? super T> code) {
		WebTask fetching = new WebTask();
		fetching.task = track("fetch", task -> get(request, type, fetching.place, answer -> {
			if (!task.isCancelled()) finish(task, () -> code.run(answer));
		}, error -> {
			if (task.isCancelled()) return;
			finish(task, () -> {
				if (fetching.onError == null || !(error instanceof WebException reason)) throw error;
				fetching.onError.run(reason);
			});
		}));
		return fetching;
	}

	/** Waits for the answer, in the middle of steps or in async code. */
	<T> T fetch(WebRequest request, Class<T> type) {
		if (!platform.isMainThread()) {
			try {
				return get(request.copy(), type);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new WebException("The thread was stopped while it waited for the answer of a website.", 0);
			}
		}
		Steps waiting = Steps.current("fetch without an answer ->", " In async(() -> { ... }) it works too.");
		List<T> answers = new ArrayList<>();
		RuntimeException[] error = {null};
		Task asking = get(request, type, new Throwable().getStackTrace(), answer -> {
			answers.add(answer);
			waiting.goOn();
		}, reason -> {
			error[0] = reason;
			waiting.goOn();
		});
		try {
			waiting.waitFor(() -> !answers.isEmpty() || error[0] != null);
		} finally {
			asking.cancel();
		}
		if (error[0] != null) throw error[0];
		return answers.getFirst();
	}

	private static <T> T get(WebRequest wanted, Class<T> type) throws InterruptedException {
		HttpRequest request = wanted.build();
		return Web.read(Web.text(request), type, request.uri().getHost());
	}

	/**
	 * Gets the answer on another thread, and gives it back on the main one.
	 *
	 * @param place where the script asked for it, for errors
	 */
	private <T> Task get(WebRequest wanted, Class<T> type, StackTraceElement[] place, Consumer<T> answered, Consumer<RuntimeException> failed) {
		WebRequest request = wanted.copy();
		Thread thread = Thread.ofVirtual().start(() -> {
			try {
				T answer = get(request, type);
				platform.runSync(() -> answered.accept(answer));
			} catch (InterruptedException e) {
				// Nobody wants it any more.
			} catch (RuntimeException e) {
				e.setStackTrace(place);
				platform.runSync(() -> failed.accept(e));
			}
		});
		return new Task() {
			@Override
			public void cancel() {
				thread.interrupt();
			}

			@Override
			public boolean isCancelled() {
				return thread.isInterrupted();
			}
		};
	}

	/** @param player null when it's from the server */
	void discord(String webhook, Player player, String message) {
		StackTraceElement[] place = new Throwable().getStackTrace();
		Discord.send(webhook, player, message, error -> {
			error.setStackTrace(place);
			report("discord", error);
		});
	}

	private Task track(String where, Function<RunningTask, Task> starter) {
		RunningTask task = new RunningTask(where);
		synchronized (tasks) {
			if (closed) {
				task.cancelled = true;
			} else {
				tasks.add(task);
				task.handle = starter.apply(task);
			}
		}
		return task;
	}

	/** Runs a task that only runs once. */
	private void finish(RunningTask task, TaskCallback code) {
		synchronized (tasks) {
			tasks.remove(task);
		}
		run(task.where, code);
	}

	/** In the time of the server's computer, in milliseconds. */
	long loadedAt() {
		return loadedAt;
	}

	/** What it registered and what's running, like "Commands" and their names. Without what there's nothing of. */
	Map<String, List<String>> parts() {
		Map<String, List<String>> parts = new LinkedHashMap<>();
		parts.put("Commands", commands.keySet().stream().map(name -> "/" + name).sorted().toList());
		parts.put("Events", List.copyOf(events));
		parts.put("Items", ScriptItem.ALL.names(this));
		parts.put("Enchantments", ScriptEnchant.ALL.names(this));
		parts.put("Biomes", ScriptBiome.ALL.names(this));
		parts.put("Mobs", ScriptMob.ALL.names(this));
		parts.put("Placeholders", Placeholders.of(this));
		parts.put("Running", running());
		List<String> others = new ArrayList<>();
		if (recipes > 0) others.add(Plural.of(recipes, "recipe"));
		if (areas != null && areas.count() > 0) others.add(Plural.of(areas.count(), "area"));
		if (entities != null) others.addAll(entities.counts());
		parts.put("Also", others);
		parts.values().removeIf(List::isEmpty);
		return parts;
	}

	/** Like "2 every" and "1 later". What script.java itself needs doesn't count. */
	private List<String> running() {
		Map<String, Integer> counts = new TreeMap<>();
		synchronized (tasks) {
			for (RunningTask task : tasks) if (OWN_TASKS.contains(task.where)) counts.merge(task.where, 1, Integer::sum);
		}
		if (!steps.isEmpty()) counts.put("steps", steps.size());
		return counts.entrySet().stream().map(count -> count.getValue() + " " + count.getKey()).toList();
	}

	Platform platform() {
		return platform;
	}

	void log(String message) {
		platform.log(Level.INFO, "[" + name + "] " + message, null);
	}

	String name() {
		return name;
	}

	private final class RunningTask implements Task {
		/** What it is, for errors. */
		private final String where;
		/** Null when the server refused the task, because it's stopping. */
		private Task handle;
		private boolean cancelled;

		private RunningTask(String where) {
			this.where = where;
		}

		@Override
		public void cancel() {
			synchronized (tasks) {
				if (cancelled) return;
				cancelled = true;
				tasks.remove(this);
				if (handle != null) handle.cancel();
			}
		}

		@Override
		public boolean isCancelled() {
			synchronized (tasks) {
				return cancelled;
			}
		}
	}
}
