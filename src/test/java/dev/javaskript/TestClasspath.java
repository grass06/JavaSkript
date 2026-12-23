package dev.javaskript;

import java.io.File;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/** The classpath the tests run with, for compiling scripts inside tests. */
public final class TestClasspath {
	private TestClasspath() {}

	public static List<Path> paths() {
		return Arrays.stream(System.getProperty("javaskript.testClasspath").split(File.pathSeparator)).map(Path::of).toList();
	}
}
