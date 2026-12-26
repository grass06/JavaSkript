package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.internal.ScriptCompiler;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

/** For tests that write script files and load them. */
abstract class ScriptFolderTest {
	private static final ScriptCompiler COMPILER = new ScriptCompiler(TestClasspath.paths());

	@TempDir
	Path folder;
	@TempDir
	Path sharedFolder;
	@TempDir
	Path settingsFolder;
	final FakePlatform platform = new FakePlatform();
	final FakeSender steve = FakeSender.player("Steve");
	ScriptManager manager;

	@BeforeEach
	void setUp() {
		manager = manager(folder, getClass().getClassLoader());
	}

	ScriptManager manager(Path folder, ClassLoader parent) {
		return new ScriptManager(folder, sharedFolder, settingsFolder, COMPILER, platform, new ErrorReporter(platform, () -> 0), parent,
				noLibraries(platform));
	}

	static Libraries noLibraries(FakePlatform platform) {
		return new Libraries(Path.of("nowhere"), List::of, _ -> List.of(), platform);
	}

	void write(String path, String text) throws IOException {
		write(folder.resolve(path), text);
	}

	void share(String path, String text) throws IOException {
		write(sharedFolder.resolve(path), text);
	}

	private static void write(Path file, String text) throws IOException {
		Files.createDirectories(file.getParent());
		Files.writeString(file, text);
	}

	void assertMessage(String pattern) {
		String last = steve.messages().getLast();
		assertTrue(last.matches(pattern), last);
	}

	static String says(String name, String text) {
		return script(name, "log(\"" + text + "\");");
	}

	/** A script whose load() starts on line 3. */
	static String script(String name, String load) {
		return "public class " + name + " extends Script {\n\tpublic void load() {\n\t\t" + load + "\n\t}\n}\n";
	}
}
