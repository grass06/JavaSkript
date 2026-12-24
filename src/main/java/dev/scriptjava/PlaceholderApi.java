package dev.scriptjava;

import me.clip.placeholderapi.PlaceholderAPI;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

/** The connection with the PlaceholderAPI plugin. Only use this class when that's there. */
final class PlaceholderApi extends PlaceholderExpansion {
	private final String version;

	private PlaceholderApi(String version) {
		this.version = version;
	}

	/** Lets scripts use its placeholders, and other plugins those of scripts. */
	static void connect(String version) {
		Placeholders.others = PlaceholderAPI::setPlaceholders;
		new PlaceholderApi(version).register();
	}

	@Override
	public String getIdentifier() {
		return Placeholders.OURS;
	}

	@Override
	public String getAuthor() {
		return "grass06";
	}

	@Override
	public String getVersion() {
		return version;
	}

	/** Otherwise /papi reload takes it away. */
	@Override
	public boolean persist() {
		return true;
	}

	@Override
	public String onRequest(OfflinePlayer player, String name) {
		return Placeholders.withCodes(player, name);
	}
}
