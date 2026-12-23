package dev.scriptjava;

import dev.scriptjava.ScriptStatus.State;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

/** The /script command. */
final class AdminCommand implements TabExecutor {
	static final List<String> SUBCOMMANDS = List.of("reload", "enable", "disable", "list", "run", "save");

	private final ScriptManager scripts;
	private final Settings settings;
	private final Consumer<CommandSender> saveVariables;

	AdminCommand(ScriptManager scripts, Settings settings, Consumer<CommandSender> saveVariables) {
		this.scripts = scripts;
		this.settings = settings;
		this.saveVariables = saveVariables;
	}

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		String what = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
		// The name of a script, which can have spaces in its folders, or code.
		String rest = args.length < 2 ? "" : String.join(" ", Arrays.copyOfRange(args, 1, args.length));
		switch (what) {
			case "reload" -> {
				if (rest.isEmpty()) askForScript(sender, "Use /script reload <script> or /script reload all.");
				else if (rest.equalsIgnoreCase("all")) reloadAll(sender);
				else scripts.reload(rest, sender);
			}
			case "enable" -> {
				if (rest.isEmpty()) askForScript(sender, "Use /script enable <script>.");
				else scripts.enable(rest, sender);
			}
			case "disable" -> {
				if (rest.isEmpty()) askForScript(sender, "Use /script disable <script>.");
				else scripts.disable(rest, sender);
			}
			case "list" -> list(sender);
			case "run" -> {
				if (canRunCode(sender)) scripts.run(rest, sender);
				else send(sender, NamedTextColor.RED, "Operators can't run code, because it can do anything on the server's computer."
						+ " To allow it, change operators-can-run-code in plugins/script.java/config.yml,"
						+ " or give someone the permission script.run.");
			}
			case "save" -> saveVariables.accept(sender);
			default -> help(sender);
		}
		return true;
	}

	private void reloadAll(CommandSender sender) {
		settings.read();
		scripts.reloadAll(sender);
	}

	/** Not everyone who can manage scripts: an operator only has power in the game, and code reaches further. */
	private boolean canRunCode(CommandSender sender) {
		return sender instanceof ConsoleCommandSender || sender.hasPermission("script.run")
				|| settings.operatorsCanRunCode() && sender instanceof Player && sender.isOp();
	}

	private static void askForScript(CommandSender sender, String usage) {
		send(sender, NamedTextColor.RED, "Which script? " + usage);
	}

	private static void help(CommandSender sender) {
		send(sender, NamedTextColor.GOLD, "script.java runs scripts written in Java.");
		help(sender, "reload <script>", "load a script again");
		help(sender, "reload all", "load every script again, and the settings");
		help(sender, "enable <script>", "turn a disabled script on");
		help(sender, "disable <script>", "turn a script off");
		help(sender, "list", "show all scripts");
		help(sender, "run <code>", "run some Java right away");
		help(sender, "save", "save the variables now");
	}

	private static void help(CommandSender sender, String usage, String what) {
		sender.sendMessage(Component.text("/script " + usage, NamedTextColor.YELLOW)
				.append(Component.text(" - " + what, NamedTextColor.GRAY)));
	}

	private void list(CommandSender sender) {
		List<ScriptStatus> all = scripts.status();
		if (all.isEmpty()) {
			send(sender, NamedTextColor.YELLOW, "There are no scripts yet. Put .java files in plugins/script.java/scripts.");
			return;
		}
		listNames(sender, "Loaded", all, State.LOADED, NamedTextColor.GREEN);
		listNames(sender, "Shared", all, State.SHARED, NamedTextColor.AQUA);
		List<ScriptStatus> failed = withState(all, State.FAILED);
		if (!failed.isEmpty()) {
			send(sender, NamedTextColor.RED, "Failed (" + failed.size() + "):");
			for (ScriptStatus script : failed) send(sender, NamedTextColor.RED, "  " + script.detail());
		}
		listNames(sender, "New, not loaded yet", all, State.NEW, NamedTextColor.YELLOW);
		listNames(sender, "Disabled", all, State.DISABLED, NamedTextColor.GRAY);
	}

	private static void listNames(CommandSender sender, String title, List<ScriptStatus> all, State state, TextColor color) {
		List<ScriptStatus> scripts = withState(all, state);
		if (scripts.isEmpty()) return;
		send(sender, color, title + " (" + scripts.size() + "): "
				+ scripts.stream().map(ScriptStatus::name).collect(Collectors.joining(", ")));
	}

	private static List<ScriptStatus> withState(List<ScriptStatus> all, State state) {
		return all.stream().filter(script -> script.state() == state).toList();
	}

	private static void send(CommandSender sender, TextColor color, String text) {
		sender.sendMessage(Component.text(text, color));
	}

	@Override
	public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
		if (args.length < 2) {
			String typed = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
			return SUBCOMMANDS.stream().filter(name -> name.startsWith(typed)).toList();
		}
		List<String> options = new ArrayList<>();
		switch (args[0].toLowerCase(Locale.ROOT)) {
			case "reload" -> {
				options.add("all");
				options.addAll(names(ScriptFile::enabled));
				scripts.sharedFiles().forEach(file -> options.add(ScriptBuilder.SHARED + file.name()));
			}
			case "disable" -> options.addAll(names(ScriptFile::enabled));
			case "enable" -> options.addAll(names(file -> !file.enabled() && file.disabledFolder() == null));
			default -> {}
		}
		// Only the last word gets replaced, so leave out the words before it.
		String before = Arrays.stream(args, 1, args.length - 1).map(word -> word + " ").collect(Collectors.joining());
		String typed = (before + args[args.length - 1]).toLowerCase(Locale.ROOT);
		return options.stream()
				.filter(name -> startsWith(name, typed) || startsWith(name.substring(name.lastIndexOf('/') + 1), typed))
				.map(name -> name.substring(before.length()))
				.toList();
	}

	private List<String> names(Predicate<ScriptFile> filter) {
		return scripts.scan().stream().filter(filter).map(ScriptFile::name).toList();
	}

	private static boolean startsWith(String name, String typedInLowerCase) {
		return name.toLowerCase(Locale.ROOT).startsWith(typedInLowerCase);
	}
}
