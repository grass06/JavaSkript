package dev.scriptjava;

import java.util.function.Supplier;
import org.bukkit.configuration.ConfigurationSection;

/** What's in config.yml. Every thread can use it. */
final class Settings {
	private final Supplier<? extends ConfigurationSection> file;
	private volatile boolean reloadOnSave;
	private volatile boolean operatorsCanRunCode;

	/** @param file reads the file */
	Settings(Supplier<? extends ConfigurationSection> file) {
		this.file = file;
	}

	void read() {
		ConfigurationSection config = file.get();
		reloadOnSave = config.getBoolean("reload-on-save");
		operatorsCanRunCode = config.getBoolean("operators-can-run-code");
	}

	/** Whether scripts load by themselves when they're saved. */
	boolean reloadOnSave() {
		return reloadOnSave;
	}

	/** Whether every operator may use /script run. */
	boolean operatorsCanRunCode() {
		return operatorsCanRunCode;
	}
}
