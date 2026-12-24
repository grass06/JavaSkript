package dev.scriptjava;

import dev.scriptjava.ArgumentType.Value;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** A command of a script that's running. */
final class RunningCommand {
	final ScriptCommand options;
	private final ScriptRuntime script;
	/** Like "/home set". */
	private final String shownName;
	/** Null when it has none. */
	private final Cooldown cooldown;

	RunningCommand(ScriptCommand options, ScriptRuntime script, Platform platform) {
		this.options = options;
		this.script = script;
		shownName = "/" + options.fullName();
		cooldown = options.cooldown <= 0 ? null : new Cooldown(options.fullName(), options.cooldown, platform);
		if (cooldown != null) cooldown.forgetOld();
	}

	boolean allows(CommandSender sender) {
		String permission = options.permission;
		// Bukkit has this too: any of "a;b" is enough.
		return permission == null || permission.isEmpty() || Stream.of(permission.split(";")).anyMatch(sender::hasPermission);
	}

	/** @throws Refusal when this one can't use the command, whatever they typed */
	CommandSender checkUser(CommandSourceStack source) throws Refusal {
		CommandSender sender = source.getSender();
		if (!allows(sender)) throw new Refusal("You don't have permission to use " + shownName + ".");
		if (!options.onlyPlayers) return sender;
		// With "/execute as Steve run ..." it's for Steve.
		if (source.getExecutor() instanceof Player player) return player;
		if (sender instanceof Player) return sender;
		throw new Refusal("Only players can use " + shownName + ".");
	}

	/** @param values what was typed, without what was left out */
	void run(CommandSender sender, List<Value> values) throws Refusal {
		Player waiting = cooldown != null && sender instanceof Player player ? player : null;
		if (waiting != null) {
			cooldown.check(waiting);
			// Before the code, so that it can reset it.
			cooldown.start(waiting);
		}
		if (script.run(shownName, () -> options.code.run(sender, words(values), args(values)))) return;
		if (waiting != null) Cooldown.reset(options.fullName(), waiting.getUniqueId());
		// Most players can't see the error itself, and without this it looks like the command did nothing.
		throw new Refusal("Something went wrong with " + shownName + ".");
	}

	private String[] words(List<Value> values) {
		if (options.pattern != null) return values.stream().map(Value::text).toArray(String[]::new);
		return values.isEmpty() ? new String[0] : values.getFirst().text().strip().split("\\s+");
	}

	private Args args(List<Value> values) {
		return options.pattern == null ? null : new Args(shownName, options.pattern.arguments(), values);
	}

	/**
	 * Asks the script what could come next.
	 *
	 * @param words what's typed so far, the last one is still being typed
	 */
	List<String> suggest(CommandSender sender, String[] words) {
		List<String> all = new ArrayList<>();
		script.run("tab completion of " + shownName, () -> {
			Collection<String> fits = options.tabCallback.run(sender, words);
			if (fits != null) all.addAll(fits);
		});
		return all;
	}
}
