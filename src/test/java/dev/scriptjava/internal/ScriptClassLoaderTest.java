package dev.scriptjava.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.TestClasspath;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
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
		Map<String, CompiledClass> classes = compile("Counter", """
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
		assertEquals("Main.java", loader.fileOf("Main$Inner"));
		assertNull(loader.fileOf("java.lang.String"));
	}

	@Test
	void findsTheLineThatThrew() throws Exception {
		ScriptClassLoader loader = load("Thrower", """
				public class Thrower {
					public static void run() { Integer.parseInt("x"); }
				}
				""");
		assertEquals("Thrower.java line 2", StackLines.place(errorFromRunning(loader, "Thrower"), "Thrower.java", loader));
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
		assertEquals("Lambdas.java line 4", StackLines.place(errorFromRunning(loader, "Lambdas"), "Lambdas.java", loader));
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
		assertEquals("Statics.java line 3", StackLines.place(error, "Statics.java", loader));
	}

	@Test
	void errorsFromElsewhereHaveNoLine() throws Exception {
		ScriptClassLoader loader = load("Quiet", "public class Quiet {}");
		RuntimeException loop = new RuntimeException("a");
		loop.initCause(new RuntimeException("b", loop));
		assertEquals("Quiet.java", StackLines.place(loop, "Quiet.java", loader));
	}

	@Test
	void errorsInSharedCodeSayWhoCalledIt() throws Exception {
		Map<String, CompiledClass> money = compile("shared/Money", """
				public class Money {
					public static void pay(Runnable after) {
						after.run();
						throw new IllegalStateException("broke");
					}
				}
				""");
		ScriptClassLoader shared = ScriptClassLoader.shared(money, getClass().getClassLoader());
		ScriptClassLoader shop = new ScriptClassLoader(compile("Shop", """
				public class Shop {
					public static void run() {
						Money.pay(() -> {});
					}
				}
				""", money), shared);
		assertEquals("shared/Money.java line 4, called by Shop.java line 3",
				StackLines.place(errorFromRunning(shop, "Shop"), "Shop.java", shop));
		ScriptClassLoader bank = new ScriptClassLoader(compile("Bank", """
				public class Bank {
					public static void run() {
						Money.pay(() ->
								Integer.parseInt("x"));
					}
				}
				""", money), shared);
		assertEquals("Bank.java line 4", StackLines.place(errorFromRunning(bank, "Bank"), "Bank.java", bank));
		// A timer that shared code started runs without a line of the script.
		Throwable alone = assertThrows(InvocationTargetException.class,
				() -> shared.loadClass("Money").getMethod("pay", Runnable.class).invoke(null, (Runnable) () -> {})).getCause();
		assertEquals("shared/Money.java line 4, called by Shop.java", StackLines.place(alone, "Shop.java", shop));
	}

	/** The compiler thinks they're in the same package, but at run time each loader has its own. */
	@Test
	void sharedCodeDoesntHaveToSayPublic() throws Exception {
		Map<String, CompiledClass> game = compile("shared/Game", """
				abstract class Game {
					static int started;
					protected int players = 2;
					private int secret = 5;
					private static class Hidden { int number = 7; }
					protected static class Score { int points; Score(int points) { this.points = points; } }
					enum Phase { LOBBY, RUNNING; Phase next() { return values()[(ordinal() + 1) % 2]; } }
					record Spot(int x) { static final Spot MIDDLE = new Spot(0); }
					interface Rule { default int limit() { return 3; } }
					abstract int start();
					int maximum() { return 10; }
					int run() { started++; return start() + maximum() + secret + new Hidden().number; }
				}
				""");
		ScriptClassLoader shared = ScriptClassLoader.shared(game, getClass().getClassLoader());
		Map<String, CompiledClass> parkour = compile("Parkour", """
				public class Parkour extends Game implements Game.Rule {
					int start() { return 1; }
					int maximum() { return 20; }
					public static String test() {
						Game game = new Parkour();
						int result = game.run();
						String phase = switch (Phase.LOBBY.next()) { case LOBBY -> "lobby"; case RUNNING -> "running"; };
						Supplier<Score> score = () -> new Score(4);
						Function<Integer, Spot> spot = Spot::new;
						return started + " " + result + " " + game.players + " " + phase + " " + score.get().points + " " + spot.apply(6).x()
								+ Spot.MIDDLE + ((Rule) game).limit();
					}
				}
				""", game);
		for (int load = 1; load <= 2; load++) {
			Class<?> loaded = new ScriptClassLoader(parkour, shared).loadClass("Parkour");
			assertEquals(load + " 33 2 running 4 6Spot[x=0]3", loaded.getMethod("test").invoke(null));
		}
		assertTrue(Modifier.isPrivate(shared.loadClass("Game").getDeclaredField("secret").getModifiers()));
	}

	private static Throwable errorFromRunning(ScriptClassLoader loader, String className) {
		return assertThrows(InvocationTargetException.class,
				() -> loader.loadClass(className).getMethod("run").invoke(null)).getCause();
	}

	private static ScriptClassLoader load(String name, String text) {
		return loader(compile(name, text));
	}

	private static ScriptClassLoader loader(Map<String, CompiledClass> classes) {
		return new ScriptClassLoader(classes, ScriptClassLoaderTest.class.getClassLoader());
	}

	private static Map<String, CompiledClass> compile(String name, String text) {
		return compile(name, text, Map.of());
	}

	private static Map<String, CompiledClass> compile(String name, String text, Map<String, CompiledClass> library) {
		CompileResult result = COMPILER.compile(Map.of(name, text), library);
		assertTrue(result.ok(), result.errors().toString());
		return result.classes();
	}
}
