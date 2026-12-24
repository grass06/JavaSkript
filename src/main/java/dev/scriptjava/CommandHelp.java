package dev.scriptjava;

import java.util.LinkedHashSet;
import java.util.Set;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.help.HelpTopic;

/** What /help says about a command of a script. */
@SuppressWarnings("deprecation")
final class CommandHelp extends HelpTopic {
	final CommandTree command;

	CommandHelp(String label, CommandTree command) {
		this.command = command;
		name = "/" + label;
		Set<String> about = new LinkedHashSet<>();
		Set<String> usages = new LinkedHashSet<>();
		for (RunningCommand one : command.commands) {
			if (!one.options.description.isEmpty()) about.add(one.options.description);
			usages.add(one.options.usage);
		}
		shortText = String.join(" / ", about);
		fullText = (about.isEmpty() ? "" : line("Description", shortText)) + line("Usage", String.join("\n", usages));
		if (command.names().size() > 1) fullText += line("Names", String.join(", ", command.names()));
	}

	private static String line(String what, String text) {
		return ChatColor.GOLD + what + ": " + ChatColor.WHITE + text + "\n";
	}

	@Override
	public boolean canSee(CommandSender sender) {
		return command.allows(sender);
	}
}
