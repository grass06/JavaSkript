package dev.jskript.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.jskript.TestClasspath;
import dev.jskript.internal.CompileResult;
import dev.jskript.internal.ScriptCompiler;
import dev.jskript.internal.ScriptSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

/** Another plugin on the server: scripts use its class and take its command. */
final class HelperPlugin {
	private static final String CODE = """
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

	private HelperPlugin() {}

	static void writeTo(Path plugins) throws IOException {
		try (ScriptCompiler compiler = new ScriptCompiler(TestClasspath.paths());
				JarOutputStream jar = new JarOutputStream(Files.newOutputStream(plugins.resolve("E2EHelper.jar")))) {
			CompileResult result = compiler.compile(ScriptSource.of("E2EHelper", CODE));
			assertEquals(List.of(), result.errors());
			for (Map.Entry<String, byte[]> type : result.classes().entrySet()) {
				add(jar, type.getKey().replace('.', '/') + ".class", type.getValue());
			}
			add(jar, "plugin.yml", PLUGIN_YML.getBytes(StandardCharsets.UTF_8));
		}
	}

	private static void add(JarOutputStream jar, String name, byte[] content) throws IOException {
		jar.putNextEntry(new JarEntry(name));
		jar.write(content);
		jar.closeEntry();
	}
}
