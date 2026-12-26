package dev.scriptjava;

import com.destroystokyo.paper.profile.ProfileProperty;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.bukkit.entity.Player;

/** The skins that one script gives to players. */
final class Skins extends Looks<ProfileProperty> {
	private static final Map<Player, List<Looks<ProfileProperty>>> SCRIPTS = new HashMap<>();

	private final ScriptRuntime script;
	/** Whose skin they get as soon as it's known. */
	private final Map<Player, String> wanted = new HashMap<>();

	Skins(ScriptRuntime script) {
		super(SCRIPTS);
		this.script = script;
	}

	/** Asks for it on another thread. */
	void wear(Player player, String name) {
		if (!player.isOnline()) return;
		wanted.put(player, name);
		StackTraceElement[] place = new Throwable().getStackTrace();
		Supplier<ProfileProperty> lookup = script.platform().skin(name);
		script.async("skin", () -> {
			ProfileProperty skin = lookup.get();
			script.later("skin", 0, () -> {
				// Meanwhile the script can want something else for them.
				if (!wanted.remove(player, name)) return;
				if (skin != null) {
					show(player, skin);
					return;
				}
				var error = new IllegalArgumentException("There's no skin of " + name + ". Is that the name of a player, and do Minecraft's servers work?");
				error.setStackTrace(place);
				throw error;
			});
		});
	}

	@Override
	void change(Player player, ProfileProperty skin) {
		script.platform().showSkin(player, skin);
	}

	@Override
	void reset(Player player) {
		wanted.remove(player);
		super.reset(player);
	}

	@Override
	void forget(Player player) {
		wanted.remove(player);
		super.forget(player);
	}
}
