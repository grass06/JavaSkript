package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.internal.CompileResult;
import dev.scriptjava.internal.CompiledClass;
import dev.scriptjava.internal.ScriptCompiler;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;

/** Jars that scripts can use. */
class LibrariesTest extends ScriptFolderTest {
	private static final String USES_IT = "import my.lib.Greeter;\n" + script("Uses", "log(Greeter.hi());");

	/** Windows doesn't delete a jar that's still open. */
	@TempDir(cleanup = CleanupMode.NEVER)
	Path jars;
	private final ScriptCompiler compiler = new ScriptCompiler(TestClasspath.paths());
	private final List<String> names = new ArrayList<>();
	private final List<List<String>> downloaded = new ArrayList<>();

	@BeforeEach
	@Override
	void setUp() {
		Libraries libraries = new Libraries(jars.resolve("libraries"), () -> names, asked -> {
			downloaded.add(asked);
			if (asked.contains("my.lib:wrong:1")) throw new IOException("There's no wrong");
			return asked.stream().map(this::download).toList();
		}, platform);
		manager = new ScriptManager(folder, sharedFolder, settingsFolder, compiler, platform, new ErrorReporter(platform, () -> 0),
				getClass().getClassLoader(), libraries);
	}

	@AfterEach
	void close() {
		manager.unloadAll();
		compiler.close();
	}

	private Path download(String name) {
		String path = "downloads/" + name.split(":")[1] + ".jar";
		return Files.exists(jars.resolve(path)) ? jars.resolve(path) : jar(path, "Greeter", "hi from " + name);
	}

	/** Writes a jar with a class that says something. */
	private Path jar(String path, String className, String text) {
		CompileResult made = compiler.compile(Map.of(className, "package my.lib;\npublic class " + className
				+ " {\n\tpublic static String hi() {\n\t\treturn \"" + text + "\";\n\t}\n}"), Map.of());
		assertEquals(List.of(), made.errors());
		Path file = jars.resolve(path);
		try {
			Files.createDirectories(file.getParent());
			try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(file))) {
				for (Map.Entry<String, CompiledClass> type : made.classes().entrySet()) {
					jar.putNextEntry(new ZipEntry(type.getKey().replace('.', '/') + ".class"));
					jar.write(type.getValue().bytes());
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return file;
	}

	@Test
	void theJarsInTheFolderCanBeUsed() throws IOException {
		write("Uses.java", USES_IT);
		manager.loadAll();
		assertEquals("Uses.java line 1: package my.lib does not exist", platform.logged().getFirst());
		platform.logs.clear();

		jar("libraries/greeter.jar", "Greeter", "hi");
		manager.reloadAll(steve.sender());
		assertEquals(List.of("Scripts can use greeter.jar.", "[Uses] hi"), platform.logged());
		assertMessage("Reloaded 1 script in \\d+ ms\\.");
		manager.run("my.lib.Greeter.hi() + 1", steve.sender());
		assertEquals("= hi1", steve.messages().getLast());

		// Nothing new, nothing to say.
		platform.logs.clear();
		manager.reloadAll(steve.sender());
		assertEquals(List.of("[Uses] hi"), platform.logged());
	}

	@Test
	void sharedCodeCanUseThem() throws IOException {
		jar("libraries/greeter.jar", "Greeter", "hi");
		jar("libraries/more/other.jar", "Other", "there");
		share("Both.java", "class Both { static String all() { return my.lib.Greeter.hi() + \" \" + my.lib.Other.hi(); } }");
		write("A.java", script("A", "log(Both.all());"));
		manager.loadAll();
		assertEquals(List.of("Scripts can use greeter.jar and other.jar.", "[A] hi there"), platform.logged().subList(0, 2));
	}

	@Test
	void aBrokenOneIsLeftOut() throws IOException {
		jar("libraries/greeter.jar", "Greeter", "hi");
		Files.writeString(jars.resolve("libraries/broken.jar"), "not a jar");
		Files.writeString(jars.resolve("libraries/notes.txt"), "not a jar either");
		write("Uses.java", USES_IT);
		manager.loadAll();
		assertTrue(platform.logged().getFirst().startsWith("Scripts can't use broken.jar ("), platform.logged().toString());
		assertEquals(List.of("Scripts can use greeter.jar.", "[Uses] hi"), platform.logged().subList(1, 3));
	}

	@Test
	void theNamesAreDownloaded() throws IOException {
		write("Uses.java", USES_IT);
		names.add("my.lib:greeter:1");
		manager.loadAll();
		assertEquals(List.of(List.of("my.lib:greeter:1")), downloaded);
		assertEquals(List.of("Scripts can use greeter.jar.", "[Uses] hi from my.lib:greeter:1"), platform.logged().subList(0, 2));

		// The rest still works when there's a mistake in one.
		platform.logs.clear();
		names.add("my.lib:wrong:1");
		manager.reloadAll(steve.sender());
		assertEquals(List.of("Can't get the library my.lib:wrong:1 (There's no wrong).", "[Uses] hi from my.lib:greeter:1"), platform.logged());

		platform.logs.clear();
		names.clear();
		manager.reloadAll(steve.sender());
		assertEquals(4, downloaded.size());
		assertEquals("Uses.java line 1: package my.lib does not exist", platform.logged().getFirst());
	}
}
