package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.internal.ScriptSource;
import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** The docs are written by hand, so this checks that nothing is missing. */
class DocsTest {
	/** Java and Adventure want these to be public. */
	private static final List<String> NOT_FOR_SCRIPTS = List.of("toString", "audiences");

	@Test
	void everyMethodHasAnExample() throws IOException {
		String examples = String.join("\n", Examples.inDocs().values());
		List<String> missing = new ArrayList<>();
		for (String method : methods(Script.class)) {
			if (!Pattern.compile("(?<![.\\w])" + method + "\\(").matcher(examples).find()) missing.add(method);
		}
		for (Class<?> type : List.of(ScriptCommand.class, ScriptItem.class, ScriptEnchant.class, ScriptMob.class, ScriptRecipe.class, Task.class, Menu.class, Form.class,
				Storage.class, Trades.class, PlayerMoney.class, Area.class, Terrain.class, ScriptBiome.class, Spot.class, Npc.class, Hologram.class, Picture.class, ScriptEntity.class, Game.class, WebRequest.class, WebTask.class, WebException.class)) {
			for (String method : methods(type)) if (!examples.contains("." + method + "(")) missing.add(method);
		}
		for (Class<?> type : List.of(AnyVariables.class, Variables.class)) {
			for (String method : methods(type)) if (!examples.contains("vars." + method + "(")) missing.add("vars." + method);
		}
		for (String method : methods(Args.class)) if (!examples.contains("args." + method + "(")) missing.add("args." + method);
		for (String method : methods(Answers.class)) if (!examples.contains("answers." + method + "(")) missing.add("answers." + method);
		assertEquals(List.of(), missing);
	}

	/** On the page, what scripts have by themselves has a color of its own. */
	@Test
	void everyMethodHasItsColor() throws IOException {
		Matcher own = Pattern.compile("(?s)const OWN = words\\(`(.*?)`\\)").matcher(Files.readString(Path.of("docs/src/highlight.ts")));
		assertTrue(own.find());
		List<String> wanted = new ArrayList<>(methods(Script.class));
		wanted.removeAll(List.of("load", "unload"));
		wanted.add("vars");
		assertEquals(wanted.stream().sorted().toList(), Stream.of(own.group(1).split("\\s+")).sorted().toList());
	}

	private static List<String> methods(Class<?> type) {
		return Arrays.stream(type.getDeclaredMethods())
				.filter(method -> !method.isSynthetic() && (method.getModifiers() & (Modifier.PUBLIC | Modifier.PROTECTED)) != 0)
				.map(Method::getName).filter(name -> !NOT_FOR_SCRIPTS.contains(name)).distinct().sorted().toList();
	}

	@Test
	void everyImportIsListed() throws IOException {
		String docs = Examples.docsText();
		assertTrue(docs.contains("`import static " + ScriptSource.STATIC_IMPORT + ".*`"));
		assertEquals(List.of(), Stream.concat(ScriptSource.WILDCARD_IMPORTS.stream(), ScriptSource.SINGLE_IMPORTS.stream())
				.filter(name -> !docs.contains("`" + name + "`")).toList());
	}

	@Test
	void everyCommandAndSettingIsListed() throws IOException {
		String docs = Examples.docsText();
		String readme = Files.readString(Path.of("README.md"));
		for (String command : AdminCommand.SUBCOMMANDS) {
			assertTrue(docs.contains("| `/script " + command), command);
			assertTrue(readme.contains("| `/script " + command), command);
		}
		Matcher texts = Pattern.compile("```yaml texts\\.yml\n(.*?)```", Pattern.DOTALL).matcher(docs);
		assertTrue(texts.find());
		YamlConfiguration written = YamlConfiguration.loadConfiguration(new StringReader(texts.group(1)));
		List<String> known = Stream.of(Texts.values()).map(text -> text.path).toList();
		for (String text : written.getKeys(true)) assertTrue(written.isConfigurationSection(text) || known.contains(text), text);
		for (String setting : YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml")).getKeys(false)) {
			assertTrue(docs.contains("| `" + setting + "` |"), setting);
		}
	}
}
