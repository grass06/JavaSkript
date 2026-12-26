package dev.scriptjava;

import dev.scriptjava.internal.SettingsText;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.SequencedMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.yaml.snakeyaml.error.YAMLException;

/** What /script edit does: it shows a script in a window in the game, and loads it again when someone saves it there. */
final class Editor {
	/** What isn't about one script. */
	static final List<String> OTHER_FILES = List.of("config.yml", "texts.yml");
	private static final Pattern NAME_AND_LINE = Pattern.compile("(.+) (\\d{1,9})");
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("d MMMM HH:mm", Locale.ENGLISH);

	private final ScriptManager scripts;
	private final Platform platform;
	private final Settings settings;
	private final Path folder;
	private final OldVersions old;
	/** Says so when someone can't. */
	private final Predicate<CommandSender> mayChange;

	/** @param folder where everything of script.java is */
	Editor(ScriptManager scripts, Platform platform, Settings settings, Path folder, Predicate<CommandSender> mayChange) {
		this.scripts = scripts;
		this.platform = platform;
		this.settings = settings;
		this.folder = folder;
		this.mayChange = mayChange;
		old = new OldVersions(folder.resolve("backups").resolve("files"));
	}

	/** @param typed the name of a script or another file, and maybe the number of a line after it */
	void open(String typed, CommandSender who) {
		if (!mayChange.test(who)) return;
		if (!(who instanceof Player player)) {
			send(who, NamedTextColor.RED, "Only players have a window for that. The files are in plugins/script.java.");
			return;
		}
		Matcher parts = NAME_AND_LINE.matcher(typed);
		boolean hasLine = parts.matches();
		String name = hasLine ? parts.group(1) : typed;
		Editable file = OTHER_FILES.stream().filter(name::equalsIgnoreCase).findFirst()
				.map(other -> new Editable(other, other, folder.resolve(other), null)).orElseGet(() -> scripts.fileToEdit(name, who));
		if (file != null) open(file, hasLine ? Integer.parseInt(parts.group(2)) : 0, player);
	}

	private void open(Editable file, int line, Player player) {
		String code;
		try {
			code = Files.readString(file.path());
		} catch (NoSuchFileException e) {
			send(player, NamedTextColor.RED, file.fileName() + " is gone.");
			platform.closeForm(player);
			return;
		} catch (IOException e) {
			send(player, NamedTextColor.RED, "Can't read " + file.fileName() + ": " + Variables.reason(e));
			platform.closeForm(player);
			return;
		}
		String problem = problem(file);
		Visit visit = new Visit(player, file, code);
		visit.text.show(line > 0 || problem == null ? line : file.lineIn(problem));
		if (problem != null) visit.above = List.of(Component.text(problem, NamedTextColor.RED));
		visit.show();
	}

	/** What's wrong in this file since the script was loaded for the last time, or null. */
	private String problem(Editable file) {
		String problem = file.script() == null ? null : scripts.problem(file.script());
		return problem != null && file.isIn(problem) ? problem : null;
	}

	/** Someone who has a file open. */
	private final class Visit {
		private final Player player;
		private final Editable file;
		private final EditedFile text;
		/** What's in the file, as far as this one knows. */
		private final String inFile;
		private List<Component> above = List.of();

		Visit(Player player, Editable file, String code) {
			this.player = player;
			this.file = file;
			inFile = code;
			text = new EditedFile(code, !file.isYaml());
		}

		private void show() {
			if (!text.fits()) {
				send(player, NamedTextColor.RED, "Line " + text.lastLine() + " of " + file.fileName() + " is too long for a window in the game.");
				platform.closeForm(player);
				return;
			}
			SequencedMap<String, Consumer<String>> buttons = new LinkedHashMap<>();
			buttons.put("Save", code -> {
				text.change(code);
				save();
			});
			if (text.hasBefore()) buttons.put(capital(text.before()), code -> go(code, text::showBefore));
			if (text.hasAfter()) buttons.put(capital(text.after()), code -> go(code, text::showAfter));
			if (!oldVersions().isEmpty()) buttons.put("Old versions", code -> {
				text.change(code);
				showOldVersions();
			});
			buttons.put("Close", code -> {
				text.change(code);
				close();
			});
			String place = text.place();
			platform.showCode(player, new CodeWindow(place.isEmpty() ? file.fileName() : file.fileName() + ", " + place, above, text.shown(), buttons));
		}

		private static String capital(String text) {
			return text.substring(0, 1).toUpperCase(Locale.ROOT) + text.substring(1);
		}

		private void go(String code, Runnable where) {
			text.change(code);
			where.run();
			above = List.of();
			show();
		}

		private void ask(String title, String line, SequencedMap<String, Runnable> buttons) {
			SequencedMap<String, Consumer<String>> all = new LinkedHashMap<>();
			buttons.forEach((name, code) -> all.put(name, _ -> code.run()));
			all.put("Back", _ -> show());
			platform.showCode(player, new CodeWindow(title, line.isEmpty() ? List.of() : List.of(Component.text(line)), null, all));
		}

		private void close() {
			if (!text.isChanged()) {
				platform.closeForm(player);
				return;
			}
			SequencedMap<String, Runnable> buttons = new LinkedHashMap<>();
			buttons.put("Save", this::save);
			buttons.put("Don't save", () -> platform.closeForm(player));
			ask("Save " + file.name() + "?", "You changed something in it.", buttons);
		}

		private void save() {
			String now;
			try {
				now = Files.exists(file.path()) ? Files.readString(file.path()) : inFile;
			} catch (IOException e) {
				now = "";
			}
			if (now.equals(inFile)) {
				save(now);
				return;
			}
			String theirs = now;
			SequencedMap<String, Runnable> buttons = new LinkedHashMap<>();
			buttons.put("Save mine", () -> save(theirs));
			buttons.put("Show the new one", () -> open(file, 0, player));
			ask("Someone else changed " + file.name(), "The file isn't the same any more as when you opened it.", buttons);
		}

		/** @param now what's in the file until then */
		private void save(String now) {
			// Maybe they could when the window opened.
			if (!mayChange.test(player)) {
				platform.closeForm(player);
				return;
			}
			String code = text.text();
			if (file.isYaml()) {
				try {
					new SettingsText(code);
				} catch (YAMLException e) {
					notSaved(e);
					return;
				}
			}
			try {
				if (!code.equals(now)) {
					keep(now);
					Files.writeString(file.path(), code);
				}
			} catch (IOException e) {
				notSaved(e);
				return;
			}
			if (file.script() != null) {
				scripts.reload(file.script(), player, () -> {
					if (problem(file) != null) open(file, 0, player);
					else platform.closeForm(player);
				});
				return;
			}
			if (OTHER_FILES.contains(file.name())) {
				settings.read();
				send(player, NamedTextColor.GREEN, "Saved " + file.name() + ".");
			} else {
				send(player, NamedTextColor.GREEN, "Saved " + file.name() + ". It's disabled, so it doesn't run.");
			}
			platform.closeForm(player);
		}

		private void notSaved(Exception why) {
			String reason = Variables.reason(why);
			above = List.of(Component.text("It isn't saved: " + reason, NamedTextColor.RED));
			Matcher line = Pattern.compile("line (\\d+):.*", Pattern.DOTALL).matcher(reason);
			if (line.matches()) text.show(Integer.parseInt(line.group(1)));
			show();
		}

		/** When that doesn't work, the script is still saved. */
		private void keep(String now) {
			try {
				old.keep(file.fileName(), now, LocalDateTime.ofInstant(Instant.ofEpochMilli(platform.currentMillis()), ZoneId.systemDefault()));
			} catch (IOException e) {
				platform.log(Level.WARNING, "Can't keep the old version of " + file.name(), e);
			}
		}

		private List<OldVersions.Version> oldVersions() {
			try {
				return old.of(file.fileName());
			} catch (IOException e) {
				platform.log(Level.WARNING, "Can't look for old versions of " + file.name(), e);
				return List.of();
			}
		}

		private void showOldVersions() {
			SequencedMap<String, Runnable> buttons = new LinkedHashMap<>();
			for (OldVersions.Version version : oldVersions()) {
				String time = TIME.format(version.until());
				String name = time;
				for (int i = 2; buttons.containsKey(name); i++) name = time + " (" + i + ")";
				buttons.put(name, () -> bringBack(version, time));
			}
			ask(file.name() + ", before it was saved at", "", buttons);
		}

		private void bringBack(OldVersions.Version version, String time) {
			try {
				text.replace(Files.readString(version.path()));
				above = List.of(Component.text("This is how it was before " + time + ". It only counts when you save it.", NamedTextColor.GRAY));
			} catch (IOException e) {
				above = List.of(Component.text("It can't be read: " + Variables.reason(e), NamedTextColor.RED));
			}
			show();
		}
	}

	private static void send(CommandSender who, TextColor color, String text) {
		who.sendMessage(Component.text(text, color));
	}
}
