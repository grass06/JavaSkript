package dev.scriptjava;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.entity.Player;

/** What one script shows above the heads of players. */
final class NameTags extends Looks<NameTag> {
	private static final Map<Player, List<Looks<NameTag>>> SCRIPTS = new HashMap<>();

	private final Platform platform;

	NameTags(Platform platform) {
		super(SCRIPTS);
		this.platform = platform;
	}

	@Override
	void change(Player player, NameTag tag) {
		platform.showNameTag(player, tag);
	}
}
