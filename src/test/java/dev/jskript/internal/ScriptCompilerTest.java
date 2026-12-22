package dev.jskript.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.jskript.TestClasspath;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

class ScriptCompilerTest {
	private static final ScriptCompiler COMPILER = new ScriptCompiler(TestClasspath.paths());

	@AfterAll
	static void close() {
		COMPILER.close();
	}

	@Test
	void compilesAScriptWithAutoImports() {
		CompileResult result = compile("Greeter", """
				public class Greeter {
					List<String> names = new ArrayList<>();
					String greet(Player player) { return "hi " + player.getName(); }
				}
				""");
		assertTrue(result.ok(), result.errors().toString());
		assertEquals(Set.of("Greeter"), result.classes().keySet());
	}

	@Test
	void ownNamesWinFromTheAutoImports() {
		for (String text : List.of(
				"public class Random extends Script { public void load() { log(new java.util.Random().nextInt()); } }",
				"public class Player extends Script { public void load() { Player me = this; } }",
				"import java.util.Vector;\nimport  static java.lang.Math.max ;\npublic class Uses { Vector<String> all = new Vector<>(max(1, 2)); }",
				"import java.util.*;\npublic class Uses { Vector v = new Vector(1, 2, 3); Set<Entity> all = new TreeSet<>(); }",
				"public class Uses { Vector v = new Vector(1, 2, 3); /* import java.awt.List; */ List<Vector> all = List.of(v); }")) {
			String name = text.replaceFirst("(?s).*?public class (\\w+).*", "$1");
			assertEquals(List.of(), compile(name, text).errors(), text);
		}
	}

	@Test
	void keepsInnerClasses() {
		CompileResult result = compile("Outer", "public class Outer { class Inner {} }");
		assertEquals(Set.of("Outer", "Outer$Inner"), result.classes().keySet());
	}

	@Test
	void reportsTheRightLineAndColumn() {
		String line = "\t\tint x = \"text\";";
		CompileResult result = compile("Broken", "public class Broken {\n\tvoid f() {\n" + line + "\n\t}\n}\n");
		assertFalse(result.ok());
		assertEquals(Set.of(), result.classes().keySet());
		CompileError error = result.errors().getFirst();
		assertEquals(3, error.line());
		assertEquals(line.indexOf('"') + 1, error.column());
		assertEquals(line, error.sourceLine());
		assertEquals("incompatible types: String cannot be converted to int", error.message());
	}

	@Test
	void theFirstLineIgnoresTheAddedImports() {
		String line = "public class First { int x = \"no\"; }";
		CompileError error = compile("First", line).errors().getFirst();
		assertEquals(1, error.line());
		assertEquals(line.indexOf('"') + 1, error.column());
		assertEquals(line, error.sourceLine());
	}

	@Test
	void explainsMissingSymbols() {
		CompileResult result = compile("Typo", "public class Typo { void f(Player p) { p.sendMesage(\"hi\"); } }");
		assertEquals("cannot find symbol: method sendMesage(String)", result.errors().getFirst().message());
	}

	@Test
	void explainsWrongArguments() {
		CompileResult result = compile("Args", "public class Args { void f(int a) {} void g() { f(); } }");
		assertEquals("method f in class Args cannot be applied to given types; required: int, found: no arguments",
				result.errors().getFirst().message());
	}

	@Test
	void explainsLambdaProblems() {
		CompileResult result = compile("Lambda",
				"public class Lambda { java.util.function.Function<String, Integer> f = text -> text; }");
		assertEquals("incompatible types: bad return type in lambda expression; String cannot be converted to Integer",
				result.errors().getFirst().message());
	}

	@Test
	void leavesOutTheListOfOtherMethods() {
		CompileResult result = compile("Tp", "public class Tp { void f(Player p) { p.teleport(\"spawn\"); } }");
		assertEquals("no suitable method found for teleport(String)", result.errors().getFirst().message());
	}

	@Test
	void keepsFullNamesWhenTwoClassesShareAName() {
		CompileResult result = compile("Mixed", "public class Mixed { java.util.Vector v = new Vector(1, 2, 3); }");
		assertEquals("incompatible types: org.bukkit.util.Vector cannot be converted to java.util.Vector",
				result.errors().getFirst().message());
	}

	@Test
	void publicClassMustMatchTheFileName() {
		String message = compile("Wrong", "public class Other {}").errors().getFirst().message();
		assertTrue(message.contains("should be declared in a file named Other.java"), message);
	}

	@Test
	void worksAgainAfterAnError() {
		assertFalse(compile("Again", "public class Again { nonsense }").ok());
		assertTrue(compile("Again", "public class Again {}").ok());
	}

	private static CompileResult compile(String name, String text) {
		return COMPILER.compile(ScriptSource.of(name, text));
	}
}
