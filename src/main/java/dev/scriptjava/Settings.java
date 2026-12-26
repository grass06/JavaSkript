package dev.scriptjava;

import java.util.List;
import java.util.function.Supplier;
import org.bukkit.configuration.ConfigurationSection;

/** What's in config.yml. Every thread can use it. */
final class Settings {
	private final Supplier<? extends ConfigurationSection> file;
	private volatile boolean reloadOnSave;
	private volatile boolean operatorsCanRunCode;
	private volatile int backups;
	private volatile List<String> libraries = List.of();
	private volatile String money;
	private volatile boolean packRequired;
	private volatile int webPort;
	private volatile String webAddress = "";
	private Runnable whenRead = () -> {};

	/** @param file reads the file */
	Settings(Supplier<? extends ConfigurationSection> file) {
		this.file = file;
	}

	void read() {
		ConfigurationSection config = file.get();
		reloadOnSave = config.getBoolean("reload-on-save");
		operatorsCanRunCode = config.getBoolean("operators-can-run-code");
		backups = config.getInt("backups");
		libraries = List.copyOf(config.getStringList("libraries"));
		money = config.getString("money", "$<amount>");
		packRequired = config.getBoolean("pack-required");
		webPort = config.getInt("web-port");
		webAddress = config.getString("web-address", "").strip().replaceAll("/+$", "");
		whenRead.run();
	}

	/** @param code runs each time after the file was read */
	void whenRead(Runnable code) {
		whenRead = code;
	}

	/** Whether scripts load by themselves when they're saved. */
	boolean reloadOnSave() {
		return reloadOnSave;
	}

	/** Whether every operator may use /script run. */
	boolean operatorsCanRunCode() {
		return operatorsCanRunCode;
	}

	/** For how many days there's a copy of the variables. */
	int backups() {
		return backups;
	}

	/** What scripts want to use from Maven Central. */
	List<String> libraries() {
		return libraries;
	}

	/** How script.java's own money looks. */
	String money() {
		return money;
	}

	/** Whether nobody can play without the resource pack. */
	boolean packRequired() {
		return packRequired;
	}

	/** Where players download it. 0 for the port of the game. */
	int webPort() {
		return webPort;
	}

	/** The address for that, like "play.example.com:25565". Empty for the one that players joined with. */
	String webAddress() {
		return webAddress;
	}
}
