package dev.scriptjava.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.TestClasspath;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

class ScriptClassLoaderTest {
	private static final ScriptCompiler COMPILER = new ScriptCompiler(TestClasspath.paths());

	@AfterAll
	static void close() {
		COMPILER.close();
	}

	@Test
	void scriptClassesHideParentOnes() throws Exception {
		ScriptClassLoader loader = load("TestClasspath", "package dev.scriptjava; public class TestClasspath {}");
		Class<?> own = loader.loadClass("dev.scriptjava.TestClasspath");
		assertNotSame(TestClasspath.class, own);
		assertSame(loader, own.getClassLoader());
		assertSame(ScriptCompiler.class, loader.loadClass(ScriptCompiler.class.getName()));
	}

	@Test
	void eachLoadHasItsOwnStatics() throws Exception {
		Map<String, byte[]> classes = compile("Counter", """
				public class Counter {
					private static int count;
					public static int next() { return ++count; }
				}
				""");
		for (int load = 0; load < 2; load++) {
			Class<?> counter = loader(classes).loadClass("Counter");
			assertEquals(1, counter.getMethod("next").invoke(null));
			assertEquals(2, counter.getMethod("next").invoke(null));
		}
	}

	@Test
	void topLevelClassesLeaveOutInnerOnes() throws Exception {
		ScriptClassLoader loader = load("Main", "public class Main { class Inner {} Runnable r = new Runnable() { public void run() {} }; } class Helper {}");
		assertEquals(List.of("Helper", "Main"), loader.topLevelClasses().stream().map(Class::getName).toList());
		assertTrue(loader.owns("Main$Inner"));
		assertFalse(loader.owns("java.lang.String"));
	}

	@Test
	void findsTheLineThatThrew() throws Exception {
		ScriptClassLoader loader = load("Thrower", """
				public class Thrower {
					public static void run() { Integer.parseInt("x"); }
				}
				""");
		assertEquals(2, StackLines.scriptLine(errorFromRunning(loader, "Thrower"), loader));
	}

	@Test
	void lambdasCountAsTheScript() throws Exception {
		ScriptClassLoader loader = load("Lambdas", """
				public class Lambdas {
					public static void run() {
						List.of(1).forEach(number -> {
							throw new IllegalStateException("inside");
						});
					}
				}
				""");
		assertEquals(4, StackLines.scriptLine(errorFromRunning(loader, "Lambdas"), loader));
	}

	@Test
	void looksInCausesWhenTheErrorItselfIsFromElsewhere() throws Exception {
		ScriptClassLoader loader = load("Statics", """
				public class Statics {
					static int number =
							Integer.parseInt("x");
					public static void run() {}
				}
				""");
		Throwable error = assertThrows(ExceptionInInitializerError.class,
				() -> loader.loadClass("Statics").getMethod("run").invoke(null));
		assertEquals(3, StackLines.scriptLine(error, loader));
	}

	@Test
	void errorsFromElsewhereHaveNoLine() throws Exception {
		ScriptClassLoader loader = load("Quiet", "public class Quiet {}");
		RuntimeException loop = new RuntimeException("a");
		loop.initCause(new RuntimeException("b", loop));
		assertEquals(-1, StackLines.scriptLine(loop, loader));
	}

	private static Throwable errorFromRunning(ScriptClassLoader loader, String className) {
		return assertThrows(InvocationTargetException.class,
				() -> loader.loadClass(className).getMethod("run").invoke(null)).getCause();
	}

	private static ScriptClassLoader load(String name, String text) {
		return loader(compile(name, text));
	}

	private static ScriptClassLoader loader(Map<String, byte[]> classes) {
		return new ScriptClassLoader(classes, ScriptClassLoaderTest.class.getClassLoader());
	}

	private static Map<String, byte[]> compile(String name, String text) {
		CompileResult result = COMPILER.compile(ScriptSource.of(name, text));
		assertTrue(result.ok(), result.errors().toString());
		return result.classes();
	}
}
