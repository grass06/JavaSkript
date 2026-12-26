package dev.scriptjava.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.error.YAMLException;

class SettingsTextTest {
	@Test
	void everythingIsText() {
		SettingsText text = new SettingsText("""
				goal: 10
				price: 1.50
				open: yes
				time: 21:30
				day: 2026-12-25
				code: 007
				name: 'It''s "me"'
				worlds: [world, 5]
				prices:
				  STONE: 1
				  1: one
				empty:
				tilde: ~
				quoted: ''
				lines: |
				  one
				  two
				""");
		assertEquals("10", text.get("goal"));
		assertEquals("1.50", text.get("price"));
		assertEquals("yes", text.get("open"));
		assertEquals("21:30", text.get("time"));
		assertEquals("2026-12-25", text.get("day"));
		assertEquals("007", text.get("code"));
		assertEquals("It's \"me\"", text.get("name"));
		assertEquals(List.of("world", "5"), text.get("worlds"));
		assertEquals(Map.of("STONE", "1", "1", "one"), text.get("prices"));
		assertEquals("1", text.get("prices.STONE"));
		assertEquals("one\ntwo\n", text.get("lines"));
		assertEquals("", text.get("quoted"));
		for (String name : List.of("empty", "tilde")) {
			assertTrue(text.has(name));
			assertNull(text.get(name));
		}
		for (String name : List.of("none", "prices.DIRT", "goal.more", "prices.STONE.more")) {
			assertFalse(text.has(name), name);
			assertNull(text.get(name), name);
		}
	}

	@Test
	void bukkitsTypesKeepTheirNumbers() {
		SettingsText text = new SettingsText("place:\n  ==: Vector\n  x: 1.0\n  y: 2.0\n  z: 3.5\nlist:\n- ==: Vector\n  x: 1.0\n  y: 0.0\n  z: 0.0\n");
		assertEquals(new Vector(1, 2, 3.5), text.get("place"));
		assertEquals(List.of(new Vector(1, 0, 0)), text.get("list"));
	}

	@Test
	void anEmptyFileHasNothing() {
		for (String nothing : List.of("", "\n\n", "# only a comment\n", "{}")) assertFalse(new SettingsText(nothing).has("goal"));
		assertThrows(YAMLException.class, () -> new SettingsText("just words"));
		assertThrows(YAMLException.class, () -> new SettingsText("- a\n- b\n"));
		assertThrows(YAMLException.class, () -> new SettingsText("a: [1, 2"));
	}

	@Test
	void newSettingsGoBelowTheOthers() {
		SettingsText text = new SettingsText("# The settings of Points.java.\n");
		text.add("goal", 10, "How many points you need.", "At least 1.");
		text.add("time", "20:00");
		text.add("messages.start", "<green>Go!", "When it starts.");
		text.add("messages.stop", "yes");
		text.add("worlds", List.of("world", "world_nether"));
		assertEquals("""
				# The settings of Points.java.

				# How many points you need.
				# At least 1.
				goal: 10

				time: '20:00'

				messages:
				  # When it starts.
				  start: <green>Go!
				  stop: 'yes'

				worlds:
				- world
				- world_nether
				""", text.toString());
		assertEquals("20:00", text.get("time"));
		assertEquals("yes", text.get("messages.stop"));
	}

	@Test
	void whatSomeoneWroteStaysTheSame() {
		SettingsText text = new SettingsText("""
				# My own words
				time:   21:30   # not the usual time
				prizes:
				    first:  { item: CAKE }
				    second: |
				      two
				      lines

				    # The last one
				    third:
				open:   Yes""");
		text.add("prizes.fourth", 4, "New");
		text.add("prizes.more.fifth", 5);
		text.add("goal", 10);
		assertEquals("""
				# My own words
				time:   21:30   # not the usual time
				prizes:
				    first:  { item: CAKE }
				    second: |
				      two
				      lines

				    # The last one
				    third:
				    # New
				    fourth: 4
				    more:
				      fifth: 5
				open:   Yes

				goal: 10
				""", text.toString());
		assertEquals("5", text.get("prizes.more.fifth"));
	}

	@Test
	void aPartOnOneLineHasNoRoom() {
		for (String text : List.of("prizes: {first: 1}\n", "prizes: none\n", "prizes:\n", "prizes: [1]\n")) {
			SettingsText settings = new SettingsText(text);
			assertFalse(settings.add("prizes.second", 2));
			assertEquals(text, settings.toString());
		}
	}

	@Test
	void theLineEndsOfWindowsStay() {
		SettingsText text = new SettingsText("goal: 10\r\nmore:\r\n  a: 1\r\n");
		text.add("more.b", 2);
		text.add("name", "x");
		assertEquals("goal: 10\r\nmore:\r\n  a: 1\r\n  b: 2\r\n\r\nname: x\r\n", text.toString());
	}

	@Test
	void theLastThingCanBeAnything() {
		for (String last : List.of("a: 1", "a:\n- 1\n- 2", "a:\n  b:\n    c: 1", "a: |\n  one\n  two", "a: \"x\n  y\"", "a:", "a:\n- b: 1\n  c: 2")) {
			SettingsText text = new SettingsText("part:\n  " + last.replace("\n", "\n  ") + "\n# About the end\nend: 5\n");
			Object before = text.get("part.a");
			assertTrue(text.add("part.z", "new"), last);
			assertEquals("new", text.get("part.z"), text.toString());
			assertEquals(before, text.get("part.a"), text.toString());
			assertTrue(text.toString().endsWith("  z: new\n# About the end\nend: 5\n"), text.toString());
		}
	}
}
