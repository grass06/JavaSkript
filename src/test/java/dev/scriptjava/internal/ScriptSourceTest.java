package dev.scriptjava.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ScriptSourceTest {
	@Test
	void addsImportsOnTheFirstLineOnly() {
		String firstLine = "public class Welcome extends Script {";
		ScriptSource source = ScriptSource.of("Welcome", firstLine + "\n}\n");
		List<String> compiled = source.compiledText().lines().toList();
		assertEquals(2, compiled.size());
		assertTrue(compiled.get(0).startsWith("import org.bukkit.*;"), compiled.get(0));
		assertTrue(compiled.get(0).endsWith(firstLine), compiled.get(0));
		assertEquals("}", compiled.get(1));
	}

	@Test
	void columnsCountTheScriptsOwnCharacters() {
		ScriptSource source = ScriptSource.of("A", "class A {\n\t\tint x;\r\n}");
		String compiled = source.compiledText();
		assertEquals(1, source.columnAt(compiled.indexOf("class A")));
		assertEquals(7, source.columnAt(compiled.indexOf("A {")));
		assertEquals(3, source.columnAt(compiled.indexOf("int x")));
		assertEquals(1, source.columnAt(compiled.lastIndexOf("}")));
	}

	@Test
	void noImportsWhenThereIsAPackage() {
		for (String text : List.of("package a;\nclass B {}\n", "// note\n/* more\n */ package a;\nclass B {}\n")) {
			ScriptSource source = ScriptSource.of("B", text);
			assertEquals(text, source.compiledText());
			assertEquals(1, source.columnAt(0));
		}
		assertTrue(ScriptSource.of("B", "packageInfo x;").compiledText().startsWith("import "), "only the word package counts");
	}

	@Test
	void keepsLinesWithWindowsLineEndingsAndByteOrderMark() {
		ScriptSource source = ScriptSource.of("A", "\uFEFFclass A {}\r\n// two\r\n");
		assertEquals("class A {}", source.line(1));
		assertEquals("// two", source.line(2));
		assertEquals("", source.line(9));
		assertEquals("", source.line(0));
		assertFalse(source.compiledText().contains("\uFEFF"));
	}

	@Test
	void namesComeFromThePath() {
		ScriptSource source = ScriptSource.of("games/Parkour", "class Parkour {}");
		assertEquals("games/Parkour", source.name());
		assertEquals("Parkour", source.className());
		assertEquals("Parkour.java", source.fileName());
	}
}
