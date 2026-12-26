package dev.scriptjava;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** The scripts in the README and in the docs. They have to work when someone copies them. */
public final class Examples {
	private static final Path DOCS = Path.of("docs/content");
	/** A topic like "## who did it", or a block of code. Code that belongs to a step in a list is indented along with it. */
	private static final Pattern PART = Pattern.compile("(?ms)^## (?<topic>.+?)$|^(?<indent> *)```(?<kind>[^\n]*)\n(?<code>.*?)^ *```$");
	private static final Pattern EVENT = Pattern.compile("(?m)^\\| `(\\w+Event)` \\|");
	private static final Pattern TYPED = Pattern.compile("(?m)^\\| `/script run (.+?)` \\|");
	private static final Pattern NAME = Pattern.compile("public class (\\w+) extends Script");
	private static final Pattern SHARED = Pattern.compile("java (shared/\\w+)\\.java");
	private static final Pattern SETTINGS = Pattern.compile("yaml settings/(\\w+)\\.yml");

	/** Code from the docs that doesn't work, and what the console says about it when it's in Hello.java. */
	public record Mistake(String code, List<String> says) {}

	private Examples() {}

	/** Their code, by the name their file should have. */
	public static Map<String, String> all() throws IOException {
		Map<String, String> scripts = new LinkedHashMap<>();
		for (MatchResult part : PART.matcher(Files.readString(Path.of("README.md"))).results().toList()) {
			if ("java".equals(part.group("kind"))) add(scripts, code(part));
		}
		inDocs().forEach((name, code) -> add(scripts, code));
		return scripts;
	}

	/** The ones in the docs. Short ones are put in a script, so that they can run too. */
	static Map<String, String> inDocs() throws IOException {
		Map<String, String> scripts = new LinkedHashMap<>();
		for (Path file : docs()) {
			String topic = "";
			String before = null;
			int number = 0;
			for (MatchResult part : PART.matcher(Files.readString(file)).results().toList()) {
				if (part.group("topic") != null) {
					topic = part.group("topic");
					number = 0;
				} else if (part.group("kind").equals("java")) {
					String name = className(group(file) + " " + topic) + (++number == 1 ? "" : number);
					String code = code(part);
					if ("skript".equals(before)) code = withContext(code);
					add(scripts, NAME.matcher(code).find() ? code : inLoad(name, code));
				}
				before = part.group("kind");
			}
		}
		StringBuilder events = new StringBuilder();
		for (String event : eventsInDocs()) events.append("on(").append(event).append(".class, event -> {});\n");
		add(scripts, inLoad("EveryEvent", events.toString()));
		return scripts;
	}

	/** The code that they share, by the path without ".java". */
	public static Map<String, String> shared() throws IOException {
		return files(SHARED);
	}

	/** The settings that some of them have at first, by the name of the script. */
	public static Map<String, String> settings() throws IOException {
		return files(SETTINGS);
	}

	/** What some of them need in config.yml. */
	public static String config() throws IOException {
		StringBuilder config = new StringBuilder();
		for (MatchResult part : PART.matcher(docsText()).results().toList()) {
			if ("yaml config.yml".equals(part.group("kind"))) config.append(code(part)).append('\n');
		}
		return config.toString();
	}

	private static Map<String, String> files(Pattern kind) throws IOException {
		Map<String, String> files = new LinkedHashMap<>();
		for (MatchResult part : PART.matcher(docsText()).results().toList()) {
			Matcher file = kind.matcher(part.group("topic") == null ? part.group("kind") : "");
			if (file.matches() && files.put(file.group(1), code(part)) != null) throw new IllegalStateException("There are two of " + file.group(1));
		}
		return files;
	}

	static List<String> eventsInDocs() throws IOException {
		return EVENT.matcher(docsText()).results().map(found -> found.group(1)).toList();
	}

	/** Code that's there to be typed after /script run. */
	public static List<String> typed() throws IOException {
		return TYPED.matcher(docsText()).results().map(found -> found.group(1)).filter(code -> !code.equals("<code>")).toList();
	}

	/** The ones that are wrong on purpose. What the console says comes right after them. */
	public static List<Mistake> mistakes() throws IOException {
		List<Mistake> mistakes = new ArrayList<>();
		for (Path file : docs()) {
			List<MatchResult> parts = PART.matcher(Files.readString(file)).results().toList();
			for (int i = 0; i < parts.size(); i++) {
				if (!"java wrong".equals(parts.get(i).group("kind"))) continue;
				String code = code(parts.get(i));
				MatchResult says = parts.get(i + 1);
				if (!"text".equals(says.group("kind"))) throw new IllegalStateException("What does the console say about this?\n" + code);
				mistakes.add(new Mistake(code.contains("class ") ? code : inLoad("Hello", code), code(says).lines().toList()));
			}
		}
		return mistakes;
	}

	static String docsText() throws IOException {
		StringBuilder text = new StringBuilder();
		for (Path file : docs()) text.append(Files.readString(file)).append('\n');
		return text.toString();
	}

	private static List<Path> docs() throws IOException {
		try (Stream<Path> files = Files.list(DOCS)) {
			return files.sorted().toList();
		}
	}

	/** "docs/content/events.md" has the topics that start with "events". */
	private static String group(Path file) {
		return file.getFileName().toString().replace(".md", "");
	}

	private static String code(MatchResult part) {
		return part.group("code").replaceAll("(?m)^" + part.group("indent"), "").stripTrailing();
	}

	/** The example has the same name as its file, and an example that's in both places has to be the same in both. */
	private static void add(Map<String, String> scripts, String code) {
		Matcher name = NAME.matcher(code);
		if (!name.find()) throw new IllegalStateException("Not a whole script:\n" + code);
		String other = scripts.put(name.group(1), code);
		if (other != null && !other.strip().equals(code.strip())) {
			throw new IllegalStateException("Two examples are called " + name.group(1));
		}
	}

	/** Lines next to Skript only say what's different there, so give them the player and the event they talk about. */
	private static String withContext(String line) {
		if (line.matches("(?s)(on|command|playerCommand|every)\\(.*")) return line;
		return "on(PlayerDropItemEvent.class, event -> {\n\tPlayer player = event.getPlayer();\n\t" + line + "\n});";
	}

	private static String inLoad(String name, String code) {
		return "public class " + name + " extends Script {\n\t@Override\n\tpublic void load() {\n"
				+ code.strip().replaceAll("(?m)^(?=.)", "\t\t") + "\n\t}\n}\n";
	}

	/** "events who did it" becomes "EventsWhoDidIt". */
	private static String className(String topic) {
		return Pattern.compile("(?:^|\\W+)(\\w)").matcher(topic).replaceAll(start -> start.group(1).toUpperCase());
	}
}
