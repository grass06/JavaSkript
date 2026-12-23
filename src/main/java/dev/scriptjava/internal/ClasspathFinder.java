package dev.scriptjava.internal;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/** Finds the jars a script can use: the server with its libraries, and every plugin. */
public final class ClasspathFinder {
	private ClasspathFinder() {}

	/**
	 * @param serverLoader the class loader of the server's own classes
	 * @param serverRoot the folder the server runs in
	 */
	public static List<Path> find(ClassLoader serverLoader, Collection<ClassLoader> pluginLoaders, Path serverRoot) {
		Set<Path> paths = new LinkedHashSet<>();
		for (ClassLoader loader = serverLoader; loader != null; loader = loader.getParent()) addJars(loader, paths);
		boolean foundServer = !paths.isEmpty();
		for (String entry : System.getProperty("java.class.path", "").split(File.pathSeparator)) {
			if (!entry.isEmpty()) paths.add(Path.of(entry));
		}
		for (ClassLoader loader : pluginLoaders) addJars(loader, paths);
		// These can also hold jars from before an update, so they're only for when the server's loader says nothing.
		if (!foundServer) {
			addJarsBelow(serverRoot.resolve("libraries"), paths);
			addJarsBelow(serverRoot.resolve("versions"), paths);
		}
		return paths.stream().map(path -> path.toAbsolutePath().normalize()).distinct().filter(Files::exists).toList();
	}

	private static void addJars(ClassLoader loader, Set<Path> paths) {
		if (!(loader instanceof URLClassLoader jars)) return;
		for (URL url : jars.getURLs()) {
			if (!url.getProtocol().equals("file")) continue;
			try {
				paths.add(Path.of(url.toURI()));
			} catch (URISyntaxException e) {
				paths.add(new File(url.getPath()).toPath());
			}
		}
	}

	private static void addJarsBelow(Path folder, Set<Path> paths) {
		if (!Files.isDirectory(folder)) return;
		try (Stream<Path> files = Files.walk(folder)) {
			paths.addAll(files.filter(file -> file.toString().endsWith(".jar")).sorted().toList());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
