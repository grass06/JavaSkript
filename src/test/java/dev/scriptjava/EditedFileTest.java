package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class EditedFileTest {
	/** The text box of the game can't show tabs, and nobody can type them there. */
	@Test
	void showsTabsAsSpaces() {
		EditedFile file = new EditedFile("class A {\n\tint a;\n\t\tint b;\n}\n", true);
		file.show(0);
		assertEquals("class A {\n    int a;\n        int b;\n}\n", file.shown());
		file.change("class A {\n    int a;\n        int c;\n      int d;\n}\n");
		assertEquals("class A {\n\tint a;\n\t\tint c;\n\t  int d;\n}\n", file.text());
	}

	@Test
	void linesThatNobodyTouchedStayExactlyTheSame() {
		String odd = "class A {  \r\n\tint a;\t// here\r\n    int b;\r\n \t int c;\r\n}";
		EditedFile file = new EditedFile(odd, true);
		file.show(0);
		assertEquals("class A {  \n    int a;    // here\n    int b;\n      int c;\n}", file.shown());
		file.change(file.shown());
		assertEquals(odd, file.text());
		assertFalse(file.isChanged());
		file.change(file.shown() + "\n    // new");
		assertEquals(odd + "\r\n\t// new", file.text());
		assertTrue(file.isChanged());
	}

	@Test
	void filesWithSpacesKeepThem() {
		EditedFile file = new EditedFile("class A {\n    int a;\n}\n", true);
		file.show(0);
		file.change("class A {\n    int a;\n    int b;\n}\n");
		assertEquals("class A {\n    int a;\n    int b;\n}\n", file.text());

		EditedFile nothingYet = new EditedFile("", true);
		nothingYet.show(0);
		assertEquals("", nothingYet.shown());
		assertFalse(nothingYet.isChanged());
		nothingYet.change("class A {\n    int a;\n}");
		assertEquals("class A {\n\tint a;\n}", nothingYet.text());
	}

	private static String numbered(int from, int to) {
		return IntStream.rangeClosed(from, to).mapToObj(i -> "line %05d %s".formatted(i, "x".repeat(88))).collect(Collectors.joining("\n"));
	}

	/** Each of these lines has 100 letters with the end. */
	@Test
	void longFilesShowAPartAtATime() {
		EditedFile file = new EditedFile(numbered(1, 250), true);
		file.show(0);
		assertEquals(numbered(1, 100), file.shown());
		assertEquals("lines 1 to 100 of 250", file.place());
		assertFalse(file.hasBefore());
		assertTrue(file.hasAfter());

		file.change("new\n" + file.shown());
		file.showAfter();
		assertEquals(numbered(101, 200), file.shown());
		assertEquals("lines 102 to 201 of 251", file.place());
		file.showAfter();
		assertEquals(numbered(201, 250), file.shown());
		assertFalse(file.hasAfter());
		file.change("");
		file.showBefore();
		assertEquals(numbered(101, 200), file.shown());
		assertEquals("new\n" + numbered(1, 200) + "\n", file.text());
		file.showBefore();
		assertEquals(numbered(1, 100), file.shown());
		file.showBefore();
		assertEquals("new", file.shown());
		assertEquals("line 1 of 202", file.place());
		assertFalse(file.hasBefore());
	}

	/** A text box starts at its end, so that's where the line is. */
	@Test
	void aLineIsNearTheEndOfWhatShows() {
		EditedFile file = new EditedFile(numbered(1, 250), true);
		file.show(150);
		assertEquals("lines 56 to 155 of 250", file.place());
		assertTrue(file.hasBefore() && file.hasAfter());
		file.show(248);
		assertEquals("lines 151 to 250 of 250", file.place());
		file.show(9999);
		assertEquals("lines 151 to 250 of 250", file.place());

		EditedFile small = new EditedFile(numbered(1, 30), true);
		small.show(2);
		assertEquals("lines 1 to 7 of 30", small.place());
		small.show(0);
		assertEquals("", small.place());
		small.show(28);
		assertEquals("", small.place());
	}

	@Test
	void saysHowTheOtherPartsAreCalled() {
		EditedFile file = new EditedFile(numbered(1, 250), true);
		file.show(150);
		assertEquals("lines 1 to 55", file.before());
		assertEquals("lines 156 to 250", file.after());
	}

	@Test
	void aVeryLongLineDoesntFit() {
		EditedFile file = new EditedFile("a\n" + "b".repeat(EditedFile.MOST + 1) + "\nc", true);
		file.show(1);
		assertEquals("a", file.shown());
		file.show(2);
		assertFalse(file.fits());
		file.show(0);
		assertTrue(file.fits());
		assertEquals("a", file.shown());
		file.showAfter();
		assertFalse(file.fits());
	}

	/** YAML doesn't allow them. */
	@Test
	void someFilesNeverGetTabs() {
		EditedFile file = new EditedFile("a: 1\n", false);
		file.show(0);
		file.change("a:\n    b: 1\n");
		assertEquals("a:\n    b: 1\n", file.text());
	}

	@Test
	void takesOverAnotherVersion() {
		EditedFile file = new EditedFile("class A {\n\tint a;\n}\n", true);
		file.replace("class A {\n}\n");
		file.show(0);
		assertEquals("class A {\n}\n", file.shown());
		assertTrue(file.isChanged());
		file.replace("class A {\n\tint a;\n}\n");
		assertFalse(file.isChanged());
	}
}
