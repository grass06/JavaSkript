package dev.scriptjava;

import dev.scriptjava.ScriptStatus.State;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** The /script command. */
final class AdminCommand implements TabExecutor {
	static final List<String> SUBCOMMANDS = List.of("reload", "enable", "disable", "list", "info", "new", "example", "get", "edit", "copy", "events", "item", "enchant", "mob", "run", "save");
	/** So many things show in /script info. */
	private static final int MOST_USES = 8;
	private static final int MOST_SCRIPTS = 20;

	private final ScriptManager scripts;
	private final Platform platform;
	private final Settings settings;
	private final Consumer<CommandSender> saveVariables;
	private final CopyCommand copy;
	private final EventsCommand events;
	private final GetCommand get;
	private final Editor editor;

	/** @param folder where everything of script.java is */
	AdminCommand(ScriptManager scripts, Platform platform, Settings settings, Consumer<CommandSender> saveVariables, Path folder) {
		this.scripts = scripts;
		this.platform = platform;
		this.settings = settings;
		this.saveVariables = saveVariables;
		copy = new CopyCommand(platform);
		events = new EventsCommand(platform);
		get = new GetCommand(scripts, platform);
		editor = new Editor(scripts, platform, settings, folder, this::checkCanRunCode);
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
			case "info" -> {
				if (rest.isEmpty()) infoAll(sender);
				else info(rest, sender);
			}
			case "new" -> {
				if (rest.isEmpty()) send(sender, NamedTextColor.RED, "How should it be called? Use /script new <name>.");
				else create(rest, BundledScripts::newScript, name -> ", and it has a command: /" + name.toLowerCase(Locale.ROOT), sender);
			}
			case "example" -> {
				if (rest.isEmpty()) listExamples(sender);
				else addExample(rest, sender);
			}
			case "get" -> {
				if (checkCanRunCode(sender)) get.run(rest, sender);
			}
			case "edit" -> {
				if (rest.isEmpty()) askForScript(sender, "Use /script edit <script>.");
				else editor.open(rest, sender);
			}
			case "copy" -> copy.run(rest.toLowerCase(Locale.ROOT), sender);
			case "events" -> events.run(sender);
			case "item" -> giveItem(sender, args);
			case "enchant" -> enchant(sender, args);
			case "mob" -> spawnMob(sender, args);
			case "run" -> {
				if (checkCanRunCode(sender)) scripts.run(rest, sender);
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

	private static void listExamples(CommandSender sender) {
		send(sender, NamedTextColor.GOLD, "These are there. Click on one, or use /script example <name>.");
		BundledScripts.all().forEach((name, about) -> sender.sendMessage(Component.text("  ")
				.append(clickable(name, ClickEvent.suggestCommand("/script example " + name), "Click to add it").color(NamedTextColor.YELLOW))
				.append(Component.text(" - " + about, NamedTextColor.GRAY))));
	}

	private void addExample(String typedName, CommandSender sender) {
		BundledScripts.all().keySet().stream().filter(name -> name.equalsIgnoreCase(typedName)).findFirst().ifPresentOrElse(
				name -> create(name, BundledScripts::code, _ -> "", sender),
				() -> send(sender, NamedTextColor.RED, "There's no example called " + typedName + ". /script example shows them all."));
	}

	private void create(String name, UnaryOperator<String> code, UnaryOperator<String> done, CommandSender sender) {
		ScriptFile file = scripts.create(name, code, done, sender);
		if (file != null) offerToChange("code", file.name(), sender);
	}

	private void offerToChange(String what, String file, CommandSender sender) {
		if (!(sender instanceof Player) || !canRunCode(sender)) return;
		sender.sendMessage(clickable("Click here to change its " + what + ".", ClickEvent.runCommand("/script edit " + file), "It opens in the game")
				.color(NamedTextColor.YELLOW));
	}

	private void giveItem(CommandSender sender, String[] args) {
		ScriptItem item = typed(ScriptItem.ALL, "item", "customItem", args, sender);
		Player player = item == null ? null : typedPlayer("Who gets it? Use /script item " + item.name + " <player>.", args, 2, sender);
		if (player == null) return;
		player.give(item.item());
		send(sender, NamedTextColor.GREEN, player.getName() + " has a new item: " + item.name + ".");
	}

	private void enchant(CommandSender sender, String[] args) {
		ScriptEnchant enchant = typed(ScriptEnchant.ALL, "enchantment", "customEnchant", args, sender);
		if (enchant == null) return;
		int level = args.length < 3 ? 1 : args[2].matches("\\d{1,3}") ? Integer.parseInt(args[2]) : 0;
		if (level < 1 || level > ScriptEnchant.MOST_LEVELS) {
			send(sender, NamedTextColor.RED, "'" + args[2] + "' isn't a level. Use /script enchant " + enchant.name + " [level] [player].");
			return;
		}
		Player player = typedPlayer("Whose item? Use /script enchant " + enchant.name + " " + level + " <player>.", args, 3, sender);
		if (player == null) return;
		ItemStack item = player.getInventory().getItemInMainHand();
		if (item.isEmpty()) {
			send(sender, NamedTextColor.RED, player.getName() + " holds nothing.");
			return;
		}
		enchant.add(item, level);
		send(sender, NamedTextColor.GREEN, "The item of " + player.getName() + " has " + Script.plain(enchant.title(level)) + " now.");
	}

	private void spawnMob(CommandSender sender, String[] args) {
		ScriptMob<?> mob = typed(ScriptMob.ALL, "mob", "customMob", args, sender);
		Player player = mob == null ? null : typedPlayer("Where? Use /script mob " + mob.name + " <player>.", args, 2, sender);
		if (player == null) return;
		if (mob.script.run(mob.name, () -> mob.spawn(player.getLocation()))) {
			send(sender, NamedTextColor.GREEN, "A " + mob.name + " is where " + player.getName() + " is.");
		}
	}

	/** The item, the enchantment or the mob with the name that's the second word. When there's none, it says so and the answer is null. */
	private static <T> T typed(Marks<T> all, String what, String method, String[] args, CommandSender sender) {
		List<String> names = all.names();
		if (names.isEmpty()) {
			send(sender, NamedTextColor.YELLOW, "No script has " + (what.equals("mob") ? "a " : "an ") + what + " now. They make one with "
					+ method + "(\"name\", ...).");
			return null;
		}
		if (args.length < 2) {
			send(sender, NamedTextColor.RED, "Which " + what + "? These are there: " + String.join(", ", names) + ".");
			return null;
		}
		T found = all.named(args[1]);
		if (found == null) {
			send(sender, NamedTextColor.RED, "There's no " + what + " called '" + args[1] + "', only " + Plural.list(names, "and") + ".");
		}
		return found;
	}

	/** The player that's this word, or the sender without one. When that's nobody, it says so and the answer is null. */
	private Player typedPlayer(String question, String[] args, int word, CommandSender sender) {
		if (args.length <= word) {
			if (sender instanceof Player self) return self;
			send(sender, NamedTextColor.RED, question);
			return null;
		}
		Player found = platform.players().stream().filter(online -> online.getName().equalsIgnoreCase(args[word])).findFirst().orElse(null);
		if (found == null) send(sender, NamedTextColor.RED, args[word] + " isn't online.");
		return found;
	}

	/** Not everyone who can manage scripts: an operator only has power in the game, and code reaches further. */
	private boolean canRunCode(CommandSender sender) {
		return sender instanceof ConsoleCommandSender || sender.hasPermission("script.run")
				|| settings.operatorsCanRunCode() && sender instanceof Player && sender.isOp();
	}

	/** The same, but someone who can't also hears why. */
	private boolean checkCanRunCode(CommandSender sender) {
		if (canRunCode(sender)) return true;
		send(sender, NamedTextColor.RED, "Operators can't run code or change scripts, because that can do anything on the server's computer."
				+ " To allow it, change operators-can-run-code in plugins/script.java/config.yml, or give someone the permission script.run.");
		return false;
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
		help(sender, "info [script]", "what a script does, and how much time it takes");
		help(sender, "new <name>", "make a new script");
		help(sender, "example [name]", "add one of the scripts from the docs");
		help(sender, "get <link>", "get a script from a website, like GitHub");
		help(sender, "edit <script> [line]", "change a script in a window in the game");
		help(sender, "copy <here|hand|block|area>", "get the code for something in the game");
		help(sender, "events", "see which events happen while you do something");
		help(sender, "item <name> [player]", "give someone an item that a script made");
		help(sender, "enchant <name> [level] [player]", "put an enchantment of a script on what someone holds");
		help(sender, "mob <name> [player]", "spawn a mob that a script made");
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
			for (ScriptStatus script : failed) sender.sendMessage(clickable("  " + script.detail(), script).color(NamedTextColor.RED));
		}
		listNames(sender, "New, not loaded yet", all, State.NEW, NamedTextColor.YELLOW);
		listNames(sender, "Disabled", all, State.DISABLED, NamedTextColor.GRAY);
	}

	private static void listNames(CommandSender sender, String title, List<ScriptStatus> all, State state, TextColor color) {
		List<ScriptStatus> scripts = withState(all, state);
		if (scripts.isEmpty()) return;
		TextComponent.Builder line = Component.text().color(color).append(Component.text(title + " (" + scripts.size() + "): "));
		for (int i = 0; i < scripts.size(); i++) {
			if (i > 0) line.append(Component.text(", "));
			line.append(clickable(scripts.get(i).name(), scripts.get(i)));
		}
		sender.sendMessage(line.build());
	}

	/** What someone wants to do with it next. When that changes something, they still have to press Enter. */
	private static Component clickable(String text, ScriptStatus script) {
		return switch (script.state()) {
			case LOADED -> clickable(text, ClickEvent.runCommand("/script info " + script.name()), "Click to see more");
			case SHARED -> clickable(text, ClickEvent.suggestCommand("/script reload " + ScriptBuilder.SHARED + script.name()), "Click to load it again");
			case DISABLED -> clickable(text, ClickEvent.suggestCommand("/script enable " + script.name()), "Click to turn it on");
			case NEW, FAILED -> clickable(text, ClickEvent.suggestCommand("/script reload " + script.name()), "Click to load it");
		};
	}

	static Component clickable(String text, ClickEvent click, String hint) {
		return Component.text(text).clickEvent(click).hoverEvent(Component.text(hint));
	}

	private void info(String typedName, CommandSender sender) {
		ScriptStatus script = scripts.status(typedName, sender);
		if (script == null) return;
		ScriptRuntime running = scripts.runtime(script.name());
		switch (script.state()) {
			case FAILED -> {
				send(sender, NamedTextColor.RED, script.name() + " doesn't work:");
				send(sender, NamedTextColor.RED, "  " + script.detail());
			}
			case DISABLED -> send(sender, NamedTextColor.GRAY, script.name() + " is disabled.");
			case NEW -> send(sender, NamedTextColor.YELLOW, script.name() + " isn't loaded yet.");
			default -> send(sender, NamedTextColor.GOLD, script.name() + " was loaded "
					+ Cooldown.describe(platform.currentMillis() - running.loadedAt()) + " ago.");
		}
		offerToChange("code", script.name(), sender);
		if (scripts.hasSettings(script.name())) offerToChange("settings", ScriptManager.SETTINGS + script.name(), sender);
		if (running == null) return;
		running.parts().forEach((title, names) -> sender.sendMessage(Component.text(title + ": ", NamedTextColor.YELLOW)
				.append(Component.text(String.join(", ", names), NamedTextColor.WHITE))));
		List<Usage.Use> uses = running.usage().uses();
		if (uses.isEmpty()) {
			send(sender, NamedTextColor.GRAY, "It didn't do anything in the last minute.");
			return;
		}
		send(sender, NamedTextColor.GRAY, "It takes " + percent(running.usage().share()) + " of the server's time:");
		for (Usage.Use use : uses.subList(0, Math.min(uses.size(), MOST_USES))) {
			sender.sendMessage(Component.text("  " + percent(use.share()) + " ", NamedTextColor.WHITE)
					.append(Component.text(use.where() + " (" + Plural.of(use.times(), "time") + ")", NamedTextColor.GRAY)));
		}
	}

	/** The ones that take the most time first. */
	private void infoAll(CommandSender sender) {
		record Share(ScriptStatus script, double share) {}
		List<Share> shares = scripts.status().stream().filter(script -> scripts.runtime(script.name()) != null)
				.map(script -> new Share(script, scripts.runtime(script.name()).usage().share()))
				.sorted(Comparator.comparingDouble(Share::share).reversed()).toList();
		if (shares.isEmpty()) {
			send(sender, NamedTextColor.YELLOW, "No script is running.");
			return;
		}
		send(sender, NamedTextColor.GOLD, "All scripts together take " + percent(shares.stream().mapToDouble(Share::share).sum())
				+ " of the server's time:");
		for (Share each : shares.subList(0, Math.min(shares.size(), MOST_SCRIPTS))) {
			sender.sendMessage(Component.text("  " + percent(each.share) + " ", NamedTextColor.WHITE)
					.append(clickable(each.script.name(), ClickEvent.runCommand("/script info " + each.script.name()), "Click to see more")
							.color(NamedTextColor.GREEN)));
		}
		if (shares.size() > MOST_SCRIPTS) send(sender, NamedTextColor.GRAY, "  and " + (shares.size() - MOST_SCRIPTS) + " more that take less");
	}

	private static String percent(double share) {
		return String.format(Locale.ROOT, "%.2f%%", share * 100);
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
			case "disable", "info" -> options.addAll(names(ScriptFile::enabled));
			case "enable" -> options.addAll(names(file -> !file.enabled() && file.disabledFolder() == null));
			case "edit" -> {
				options.addAll(names(_ -> true));
				scripts.sharedFiles().forEach(file -> options.add(ScriptBuilder.SHARED + file.name()));
				names(file -> scripts.hasSettings(file.name())).forEach(name -> options.add(ScriptManager.SETTINGS + name));
				options.addAll(Editor.OTHER_FILES);
			}
			case "example" -> options.addAll(BundledScripts.all().keySet());
			case "copy" -> options.addAll(CopyCommand.THINGS);
			case "item" -> {
				return completeWords(args, ScriptItem.ALL.names(), playerNames());
			}
			case "mob" -> {
				return completeWords(args, ScriptMob.ALL.names(), playerNames());
			}
			case "enchant" -> {
				ScriptEnchant enchant = ScriptEnchant.ALL.named(args[1]);
				List<String> levels = enchant == null ? List.of() : IntStream.rangeClosed(1, enchant.levels).mapToObj(String::valueOf).toList();
				return completeWords(args, ScriptEnchant.ALL.names(), levels, playerNames());
			}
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

	/** @param words what can be the second word, the third word and so on */
	@SafeVarargs
	private static List<String> completeWords(String[] args, List<String>... words) {
		if (args.length - 2 >= words.length) return List.of();
		String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
		return words[args.length - 2].stream().filter(word -> startsWith(word, typed)).toList();
	}

	private List<String> playerNames() {
		return platform.players().stream().map(Player::getName).sorted(String.CASE_INSENSITIVE_ORDER).toList();
	}

	private List<String> names(Predicate<ScriptFile> filter) {
		return scripts.scan().stream().filter(filter).map(ScriptFile::name).toList();
	}

	private static boolean startsWith(String name, String typedInLowerCase) {
		return name.toLowerCase(Locale.ROOT).startsWith(typedInLowerCase);
	}
}
