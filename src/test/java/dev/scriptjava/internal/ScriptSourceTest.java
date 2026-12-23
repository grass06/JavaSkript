package dev.scriptjava.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ScriptSourceTest {
	@Test
	void addsImportsOnTheFirstLineOnly() {
		String firstLine = "public class Welcome extends Script {";
		ScriptSource source = ScriptSource.of("Welcome", firstLine + "\n}\n", Set.of());
		List<String> compiled = source.compiledText().lines().toList();
		assertEquals(2, compiled.size());
		assertTrue(compiled.get(0).startsWith("import org.bukkit.*;"), compiled.get(0));
		assertTrue(compiled.get(0).endsWith(firstLine), compiled.get(0));
		assertEquals("}", compiled.get(1));
	}

	@Test
	void columnsCountTheScriptsOwnCharacters() {
		ScriptSource source = ScriptSource.of("A", "class A {\n\t\tint x;\r\n}", Set.of());
		String compiled = source.compiledText();
		assertEquals(1, source.columnAt(compiled.indexOf("class A")));
		assertEquals(7, source.columnAt(compiled.indexOf("A {")));
		assertEquals(3, source.columnAt(compiled.indexOf("int x")));
		assertEquals(1, source.columnAt(compiled.lastIndexOf("}")));
	}

	@Test
	void noImportsWhenThereIsAPackage() {
		for (String text : List.of("package a;\nclass B {}\n", "// note\n/* more\n */ package a;\nclass B {}\n")) {
			ScriptSource source = ScriptSource.of("B", text, Set.of());
			assertEquals(text, source.compiledText());
			assertEquals(1, source.columnAt(0));
		}
		assertTrue(ScriptSource.of("B", "packageInfo x;", Set.of()).compiledText().startsWith("import "), "only the word package counts");
	}

	@Test
	void keepsLinesWithWindowsLineEndingsAndByteOrderMark() {
		ScriptSource source = ScriptSource.of("A", "\uFEFFclass A {}\r\n// two\r\n", Set.of());
		assertEquals("class A {}", source.line(1));
		assertEquals("// two", source.line(2));
		assertEquals("", source.line(9));
		assertEquals("", source.line(0));
		assertFalse(source.compiledText().contains("\uFEFF"));
	}

	@Test
	void theFileNameHasItsFolders() {
		ScriptSource source = ScriptSource.of("games/Parkour", "class Parkour {}", Set.of());
		assertEquals("games/Parkour.java", source.fileName());
	}
}
