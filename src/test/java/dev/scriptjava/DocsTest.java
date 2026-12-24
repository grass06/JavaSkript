package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.internal.ScriptSource;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** The docs are written by hand, so this checks that nothing is missing. */
class DocsTest {
	@Test
	void everyMethodHasAnExample() throws IOException {
		String examples = String.join("\n", Examples.inDocs().values());
		List<String> missing = new ArrayList<>();
		for (String method : methods(Script.class)) {
			if (!Pattern.compile("(?<![.\\w])" + method + "\\(").matcher(examples).find()) missing.add(method);
		}
		for (Class<?> type : List.of(ScriptCommand.class, Task.class, Menu.class)) {
			for (String method : methods(type)) if (!examples.contains("." + method + "(")) missing.add(method);
		}
		for (Class<?> type : List.of(AbstractVariables.class, Variables.class)) {
			for (String method : methods(type)) if (!examples.contains("vars." + method + "(")) missing.add("vars." + method);
		}
		for (String method : methods(Args.class)) if (!examples.contains("args." + method + "(")) missing.add("args." + method);
		assertEquals(List.of(), missing);
	}

	private static List<String> methods(Class<?> type) {
		return Arrays.stream(type.getDeclaredMethods())
				.filter(method -> !method.isSynthetic() && (method.getModifiers() & (Modifier.PUBLIC | Modifier.PROTECTED)) != 0)
				.map(Method::getName).filter(name -> !name.equals("toString")).distinct().sorted().toList();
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
		for (String setting : YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml")).getKeys(false)) {
			assertTrue(docs.contains("| `" + setting + "` |"), setting);
		}
	}
}
