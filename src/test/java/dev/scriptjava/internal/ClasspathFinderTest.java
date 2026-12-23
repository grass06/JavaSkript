package dev.scriptjava.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClasspathFinderTest {
	@TempDir
	private Path folder;

	@Test
	void serverJarsComeFirstThenPlugins() throws IOException {
		Path server = jar("versions/26.2/paper 26.2.jar");
		Path library = jar("libraries/net/kyori/adventure-api-5.jar");
		jar("libraries/net/kyori/adventure-api-4.jar");
		Path plugin = jar("plugins/Economy.jar");
		try (URLClassLoader parent = loader(null, library);
				URLClassLoader serverLoader = loader(parent, server);
				URLClassLoader pluginLoader = loader(serverLoader, plugin)) {
			assertEquals(List.of(server, library, plugin), find(serverLoader, pluginLoader));
		}
	}

	@Test
	void searchesTheServersFoldersWhenItsLoaderHasNoJars() throws IOException {
		Path server = jar("versions/26.2/paper-26.2.jar");
		Path library = jar("libraries/net/kyori/adventure-api-5.jar");
		Files.createFile(folder.resolve("libraries/readme.txt"));
		Path plugin = jar("plugins/Economy.jar");
		try (URLClassLoader pluginLoader = loader(null, plugin)) {
			assertEquals(List.of(plugin, library, server), find(ClassLoader.getPlatformClassLoader(), pluginLoader));
		}
	}

	@Test
	void skipsMissingAndRepeatedPaths() throws IOException {
		Path plugin = jar("plugins/Economy.jar");
		try (URLClassLoader first = loader(null, plugin, folder.resolve("plugins/Gone.jar"));
				URLClassLoader second = loader(null, plugin)) {
			assertEquals(List.of(plugin), find(first, first, second));
		}
	}

	@Test
	void includesTheJavaClassPath() {
		List<Path> paths = ClasspathFinder.find(ClassLoader.getPlatformClassLoader(), List.of(), folder);
		String first = System.getProperty("java.class.path").split(java.io.File.pathSeparator)[0];
		assertTrue(paths.contains(Path.of(first).toAbsolutePath().normalize()), paths + " should have " + first);
	}

	/** What the finder returns, without the class path of the tests themselves. */
	private List<Path> find(ClassLoader serverLoader, ClassLoader... pluginLoaders) {
		return ClasspathFinder.find(serverLoader, List.of(pluginLoaders), folder).stream()
				.filter(path -> path.startsWith(folder))
				.toList();
	}

	private Path jar(String path) throws IOException {
		Path jar = folder.resolve(path);
		Files.createDirectories(jar.getParent());
		return Files.createFile(jar);
	}

	private static URLClassLoader loader(ClassLoader parent, Path... jars) throws IOException {
		URL[] urls = new URL[jars.length];
		for (int i = 0; i < jars.length; i++) urls[i] = jars[i].toUri().toURL();
		return new URLClassLoader(urls, parent);
	}
}
