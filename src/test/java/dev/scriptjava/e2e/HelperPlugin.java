package dev.scriptjava.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.scriptjava.TestClasspath;
import dev.scriptjava.internal.CompileResult;
import dev.scriptjava.internal.CompiledClass;
import dev.scriptjava.internal.ScriptCompiler;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

/** Other plugins on the server: scripts use their classes and take a command from one. */
final class HelperPlugin {
	private static final String PLUGIN = """
			package e2e.helper;

			public class E2EHelper extends org.bukkit.plugin.java.JavaPlugin {
				public static String greet(String name) { return "hello " + name + " from the helper"; }

				@Override
				public boolean onCommand(org.bukkit.command.CommandSender sender, org.bukkit.command.Command command, String label, String[] args) {
					sender.sendMessage("the helper's own command");
					return true;
				}
			}
			""";
	private static final String PLUGIN_YML = """
			name: E2EHelper
			version: '1'
			main: e2e.helper.E2EHelper
			api-version: '26.2'
			commands:
			  helpercmd: {}
			""";

	/** Paper keeps plugins of this kind apart from each other. */
	private static final String PAPER_PLUGIN = """
			package e2e.paperhelper;

			public class E2EPaperHelper extends org.bukkit.plugin.java.JavaPlugin {
				public static String greet(String name) { return "hello " + name + " from the Paper helper"; }
			}
			""";
	private static final String PAPER_PLUGIN_YML = """
			name: E2EPaperHelper
			version: '1'
			main: e2e.paperhelper.E2EPaperHelper
			api-version: '26.2'
			""";

	private HelperPlugin() {}

	static void writeBothTo(Path plugins) throws IOException {
		write(plugins.resolve("E2EHelper.jar"), "E2EHelper", PLUGIN, "plugin.yml", PLUGIN_YML);
		write(plugins.resolve("E2EPaperHelper.jar"), "E2EPaperHelper", PAPER_PLUGIN, "paper-plugin.yml", PAPER_PLUGIN_YML);
	}

	/** Not a plugin, only code that scripts can use. */
	static void writeLibraryTo(Path folder) throws IOException {
		write(folder.resolve("E2ELibrary.jar"), "Greeter", """
				package e2e.library;

				public class Greeter {
					public static String greet(String who) {
						return "Hello " + who;
					}
				}
				""", "about.txt", "Says hello");
	}

	private static void write(Path file, String className, String code, String ymlName, String yml) throws IOException {
		try (ScriptCompiler compiler = new ScriptCompiler(TestClasspath.paths());
				JarOutputStream jar = new JarOutputStream(Files.newOutputStream(file))) {
			CompileResult result = compiler.compile(Map.of(className, code), Map.of());
			assertEquals(List.of(), result.errors());
			for (Map.Entry<String, CompiledClass> type : result.classes().entrySet()) {
				add(jar, type.getKey().replace('.', '/') + ".class", type.getValue().bytes());
			}
			add(jar, ymlName, yml.getBytes(StandardCharsets.UTF_8));
		}
	}

	private static void add(JarOutputStream jar, String name, byte[] content) throws IOException {
		jar.putNextEntry(new JarEntry(name));
		jar.write(content);
		jar.closeEntry();
	}
}
