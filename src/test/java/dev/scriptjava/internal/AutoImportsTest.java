package dev.scriptjava.internal;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.scriptjava.TestClasspath;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Scripts get these imports without asking, so none of them may make a name ambiguous. */
class AutoImportsTest {
	@Test
	void namesInTwoPackagesAreSettledByASingleImport() throws IOException {
		Map<String, Set<String>> packagesByClass = new TreeMap<>();
		publicClasses().forEach((pkg, classes) ->
				classes.forEach(name -> packagesByClass.computeIfAbsent(name, n -> new TreeSet<>()).add(pkg)));
		packagesByClass.values().removeIf(packages -> packages.size() == 1);
		ScriptSource.SINGLE_IMPORTS.forEach(name -> packagesByClass.remove(name.substring(name.lastIndexOf('.') + 1)));
		assertEquals(Map.of(), packagesByClass);
	}

	@Test
	void everyImportExists() throws IOException {
		Map<String, Set<String>> classes = publicClasses();
		for (String pkg : ScriptSource.WILDCARD_IMPORTS) {
			if (!pkg.equals("dev.scriptjava")) assertFalse(classes.get(pkg).isEmpty(), pkg);
		}
		for (String name : ScriptSource.SINGLE_IMPORTS) {
			assertDoesNotThrow(() -> Class.forName(name, false, getClass().getClassLoader()), name);
		}
	}

	private Map<String, Set<String>> publicClasses() throws IOException {
		Map<String, Set<String>> found = new TreeMap<>();
		for (String pkg : ScriptSource.WILDCARD_IMPORTS) found.put(pkg, pkg.startsWith("java.") ? javaClasses(pkg) : new TreeSet<>());
		for (Path entry : TestClasspath.paths()) {
			for (String file : files(entry)) {
				if (!file.endsWith(".class") || file.contains("$") || !file.contains("/")) continue;
				String name = file.substring(0, file.length() - ".class".length()).replace('/', '.');
				Set<String> classes = found.get(name.substring(0, name.lastIndexOf('.')));
				if (classes != null && isPublic(name)) classes.add(name.substring(name.lastIndexOf('.') + 1));
			}
		}
		return found;
	}

	/** Java's own classes aren't in a jar. */
	private static Set<String> javaClasses(String pkg) throws IOException {
		Path folder = FileSystems.getFileSystem(URI.create("jrt:/")).getPath("modules/java.base", pkg.replace('.', '/'));
		try (Stream<Path> files = Files.list(folder)) {
			return files.map(file -> file.getFileName().toString())
					.filter(file -> file.endsWith(".class") && !file.contains("$"))
					.map(file -> file.substring(0, file.length() - ".class".length()))
					.filter(name -> isPublic(pkg + "." + name))
					.collect(Collectors.toCollection(TreeSet::new));
		}
	}

	private static Set<String> files(Path entry) throws IOException {
		Set<String> names = new TreeSet<>();
		if (Files.isDirectory(entry)) {
			try (Stream<Path> files = Files.walk(entry)) {
				files.forEach(file -> names.add(entry.relativize(file).toString().replace('\\', '/')));
			}
		} else if (Files.isRegularFile(entry)) {
			try (JarFile jar = new JarFile(entry.toFile())) {
				jar.stream().forEach(file -> names.add(file.getName()));
			}
		}
		return names;
	}

	private static boolean isPublic(String className) {
		try {
			return Modifier.isPublic(Class.forName(className, false, AutoImportsTest.class.getClassLoader()).getModifiers());
		} catch (ClassNotFoundException | LinkageError e) {
			return true;
		}
	}
}
