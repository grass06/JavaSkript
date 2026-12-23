package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.FakePlatform.FakeBoard;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SidebarTest extends RunningScriptTest {
	private final FakeSender steve = FakeSender.player("Steve");
	private final Player player = steve.player();
	private TestScript script;

	@BeforeEach
	void show() throws Throwable {
		script = start(it -> it.sidebar(player, "<gold>My server", "<red>Kills: 5", "", "Ping: 20 ms"));
	}

	private FakeBoard board() {
		return platform.boards.get(player);
	}

	private List<String> lines() {
		return Arrays.stream(board().lines).filter(Objects::nonNull).toList();
	}

	@Test
	void itShowsATitleAndLines() {
		assertEquals("My server", board().title);
		assertEquals(List.of("Kills: 5", "", "Ping: 20 ms"), lines());
		assertTrue(board().visible);
	}

	@Test
	void onlyWhatsDifferentIsSent() {
		FakeBoard board = board();
		board.sent.clear();
		script.sidebar(player, "<gold>My server", "<red>Kills: 5", "", "Ping: 20 ms");
		assertEquals(List.of(), board.sent);
		script.sidebar(player, "<gold>My server", "<red>Kills: 6", "", "Ping: 20 ms", "New");
		assertEquals(List.of("0 Kills: 6", "3 New"), board.sent);
		script.sidebar(player, "<gold>Another", "<red>Kills: 6");
		assertEquals(List.of("title Another", "1 null", "2 null", "3 null"), board.sent.subList(2, board.sent.size()));
		assertEquals(List.of("Kills: 6"), lines());
		assertEquals(Map.of(player, board), platform.boards);
	}

	@Test
	void theLinesCanBeAList() {
		script.sidebar(player, "Title", List.of("a", "b"));
		assertEquals(List.of("a", "b"), lines());
	}

	@Test
	void thereIsRoomFor15Lines() {
		script.sidebar(player, "Title", Collections.nCopies(15, "x"));
		assertEquals(15, lines().size());
		assertEquals("A sidebar can have up to 15 lines, not 16.", assertThrows(IllegalArgumentException.class,
				() -> script.sidebar(player, "Title", Collections.nCopies(16, "x"))).getMessage());
	}

	@Test
	void theyCanBeHidden() {
		FakeBoard first = board();
		script.hideSidebar(player);
		script.hideSidebar(player);
		assertTrue(first.removed);
		script.sidebar(player, "Back", "a");
		assertNotSame(first, board());
		assertEquals(List.of("title Back", "0 a"), board().sent);
	}

	@Test
	void theyGoWithTheScript() {
		FakeBoard board = board();
		assertFalse(board.removed);
		runtime.close();
		assertTrue(board.removed);
		platform.boards.clear();
		script.sidebar(player, "Late", "a");
		script.hideSidebar(player);
		assertEquals(Map.of(), platform.boards);
	}

	@Test
	void whoeverLeavesHasNoneAnymore() {
		FakeBoard board = board();
		platform.fire(new PlayerQuitEvent(player, Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
		assertTrue(board.removed);
		// A timer that still knows them
		steve.online = false;
		platform.boards.clear();
		script.sidebar(player, "Late", "a");
		assertEquals(Map.of(), platform.boards);
	}
}
