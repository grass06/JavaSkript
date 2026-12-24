package dev.scriptjava;

import dev.scriptjava.internal.ClasspathFinder;
import dev.scriptjava.internal.ScriptCompiler;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.plugin.java.JavaPlugin;

/** The plugin: starts everything, and saves and stops it again. */
public final class ScriptJava extends JavaPlugin implements Listener {
	private static final long AUTOSAVE_TICKS = 5 * 60 * 20;
	private static final long LOOK_TICKS = 10;

	private final Settings settings = new Settings(this::readConfig);
	private Path variablesFile;
	private ScriptCompiler compiler;
	private ScriptManager scripts;
	private boolean scriptsLoaded;

	@Override
	public void onEnable() {
		if (!ScriptCompiler.available()) {
			getLogger().severe("script.java needs a JDK to compile scripts, but this server runs on a Java without a compiler: "
					+ System.getProperty("java.home") + ". Start the server with a JDK, for example Eclipse Temurin.");
			getServer().getPluginManager().disablePlugin(this);
			return;
		}
		Path scriptsFolder = getDataPath().resolve("scripts");
		Path sharedFolder = getDataPath().resolve("shared");
		variablesFile = getDataPath().resolve("variables.yml");
		try {
			if (Files.notExists(scriptsFolder)) writeExample(scriptsFolder);
			Files.createDirectories(sharedFolder);
			Script.vars.load(variablesFile, getLogger()::warning);
		} catch (IOException e) {
			getLogger().log(Level.SEVERE, "script.java can't use its folder, so it turns itself off", e);
			getServer().getPluginManager().disablePlugin(this);
			return;
		}

		settings.read();
		BukkitPlatform platform = new BukkitPlatform(this);
		// The last one to add commands, so that the ones of scripts go before the ones of plugins.
		getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS
				.newHandler(event -> platform.newDispatcher(event.registrar().getDispatcher())).priority(Integer.MAX_VALUE));
		compiler = new ScriptCompiler(findClasspath());
		scripts = new ScriptManager(scriptsFolder, sharedFolder, compiler, platform,
				new ErrorReporter(platform, () -> System.nanoTime() / 1_000_000), getClassLoader());
		if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) PlaceholderApi.connect(getPluginMeta().getVersion());
		getCommand("script").setExecutor(new AdminCommand(scripts, settings, this::saveVariables));
		getServer().getPluginManager().registerEvents(this, this);
		// For when the server is running already and that event is over.
		getServer().getScheduler().runTask(this, this::loadScripts);
		getServer().getScheduler().runTaskTimerAsynchronously(this, this::autosave, AUTOSAVE_TICKS, AUTOSAVE_TICKS);
	}

	private FileConfiguration readConfig() {
		saveDefaultConfig();
		reloadConfig();
		return getConfig();
	}

	private void writeExample(Path scriptsFolder) throws IOException {
		Files.createDirectories(scriptsFolder);
		try (InputStream example = getResource("example/Welcome.java")) {
			Files.copy(example, scriptsFolder.resolve("-Welcome.java"));
		}
	}

	private List<Path> findClasspath() {
		List<ClassLoader> plugins = Arrays.stream(getServer().getPluginManager().getPlugins())
				.map(plugin -> plugin.getClass().getClassLoader())
				.toList();
		return ClasspathFinder.find(getServer().getClass().getClassLoader(), plugins, Path.of(""));
	}

	/** By now every plugin and world is there, so scripts can use them. */
	@EventHandler(priority = EventPriority.MONITOR)
	public void onServerLoad(ServerLoadEvent event) {
		loadScripts();
	}

	private void loadScripts() {
		if (scriptsLoaded) return;
		scriptsLoaded = true;
		scripts.loadAll();
		getServer().getScheduler().runTaskTimerAsynchronously(this, () -> {
			if (settings.reloadOnSave()) scripts.lookForChanges();
		}, LOOK_TICKS, LOOK_TICKS);
	}

	private void autosave() {
		if (Script.vars.isDirty()) save();
	}

	private void saveVariables(CommandSender who) {
		if (save()) who.sendMessage(Component.text("Saved the variables.", NamedTextColor.GREEN));
		else who.sendMessage(Component.text("The variables can't be saved. The console says why.", NamedTextColor.RED));
	}

	private boolean save() {
		try {
			Script.vars.save(variablesFile);
			return true;
		} catch (IOException | RuntimeException e) {
			getLogger().log(Level.SEVERE, "Can't save the variables", e);
			return false;
		}
	}

	@Override
	public void onDisable() {
		if (scripts == null) return;
		scripts.unloadAll();
		if (Script.vars.isDirty()) save();
		compiler.close();
	}
}
