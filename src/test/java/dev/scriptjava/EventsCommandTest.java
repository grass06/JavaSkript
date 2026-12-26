package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.destroystokyo.paper.event.server.ServerTickStartEvent;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.event.Event;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.weather.WeatherChangeEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** /script events, which shows what happens while someone does something. */
class EventsCommandTest {
	private final FakePlatform platform = new FakePlatform();
	private final FakeWorld world = new FakeWorld("world");
	private final FakeSender steve = FakeSender.player("Steve");
	private final FakeSender alex = FakeSender.player("Alex");
	private final EventsCommand events = new EventsCommand(platform);
	private Block stone;

	@BeforeEach
	void setUp() {
		stone = world.block(1, 60, -2);
		stone.setType(Material.STONE);
	}

	private void run(FakeSender who) {
		events.run(who.sender());
		platform.tick(1);
	}

	private static Component name(Component line) {
		return line.children().getLast();
	}

	private static String copied(Component line) {
		assertEquals(ClickEvent.Action.COPY_TO_CLIPBOARD, name(line).clickEvent().action());
		return ((ClickEvent.Payload.Text) name(line).clickEvent().payload()).value();
	}

	private static List<String> hint(Component line) {
		return FakeSender.plain((Component) name(line).hoverEvent().value()).lines().toList();
	}

	@Test
	void showsWhatSomeoneDoesRightAway() {
		run(steve);
		assertEquals(List.of("Do something in the game now. For 10 seconds I'll show what happens. A click copies the code for it."), steve.messages());
		steve.received.clear();
		for (int i = 0; i < 2; i++) platform.fire(new BlockBreakEvent(stone, steve.player()));
		assertEquals(List.of("  BlockBreakEvent"), steve.messages(), "once is enough");
		assertEquals("on(BlockBreakEvent.class, event -> {\n\tPlayer player = event.getPlayer();\n\t\n});", copied(steve.received.getFirst()));
		assertEquals(List.of("event.getPlayer() = Steve", "event.getBlock() = STONE at 1 60 -2", "event.getExpToDrop() = 0", "event.isCancelled() = false",
				"event.isDropItems() = true", "event.setCancelled(boolean)", "event.setDropItems(boolean)", "event.setExpToDrop(int)"),
				hint(steve.received.getFirst()));

		steve.received.clear();
		platform.fire(new PlayerJoinEvent(steve.player(), Component.text("hi")));
		assertEquals(List.of("event.getPlayer() = Steve", "event.joinMessage() = \"hi\"", "event.joinMessage(Component)"), hint(steve.received.getFirst()));
	}

	@Test
	void theRestComesAtTheEnd() {
		run(steve);
		steve.received.clear();
		for (int i = 0; i < 3; i++) platform.fire(new PlayerQuitEvent(alex.player(), Component.empty(), null));
		platform.fire(new BlockBreakEvent(stone, alex.player()));
		platform.fire(new BlockBreakEvent(stone, steve.player()));
		platform.fire(new PlayerExpChangeEvent(alex.player(), 5));
		assertEquals(List.of("  BlockBreakEvent"), steve.messages());
		steve.received.clear();
		platform.tick(EventsCommand.SECONDS * 20 - 2);
		assertEquals(List.of(), steve.messages());
		platform.tick(1);
		assertEquals(List.of("That's it. These happened too, maybe not because of you:", "  PlayerQuitEvent", "  PlayerExpChangeEvent"), steve.messages());
		assertEquals("event.getPlayer() = Alex", hint(steve.received.get(1)).getFirst());
		assertTrue(platform.listeners.isEmpty());
		steve.received.clear();
		platform.fire(new BlockBreakEvent(stone, steve.player()));
		assertEquals(List.of(), steve.messages());
	}

	@Test
	void aSecondTimeStartsAgain() {
		run(steve);
		run(alex);
		platform.fire(new BlockBreakEvent(stone, steve.player()));
		platform.tick(100);
		run(steve);
		steve.received.clear();
		platform.fire(new BlockBreakEvent(stone, steve.player()));
		assertEquals(List.of("  BlockBreakEvent"), steve.messages());
		platform.tick(150);
		assertEquals(1, steve.messages().size(), "the first one doesn't end it");
		assertEquals(List.of("That's it. These happened too, maybe not because of you:", "  BlockBreakEvent"), alex.messages().subList(1, 3));
		platform.tick(50);
		assertEquals("That's it.", steve.messages().getLast());
		assertTrue(platform.listeners.isEmpty());
	}

	/** The console does nothing in the game. */
	@Test
	void theConsoleSeesEverythingAtTheEnd() {
		FakeSender console = FakeSender.console();
		run(console);
		platform.fire(new WeatherChangeEvent(world.world(), true));
		platform.fire(new BlockBreakEvent(stone, steve.player()));
		platform.tick(EventsCommand.SECONDS * 20);
		assertEquals(List.of("For 10 seconds I'll look at what happens.", "These happened:", "  WeatherChangeEvent", "  BlockBreakEvent"), console.messages());
		assertEquals("on(WeatherChangeEvent.class, event -> {\n\t\n});", copied(console.received.get(2)));
		console.received.clear();
		run(console);
		platform.tick(EventsCommand.SECONDS * 20);
		assertEquals("Nothing happened.", console.messages().getLast());
	}

	@Test
	void whoLeavesDoesNotNeedIt() {
		run(steve);
		steve.received.clear();
		steve.online = false;
		platform.fire(new PlayerQuitEvent(steve.player(), Component.empty(), null));
		platform.tick(EventsCommand.SECONDS * 20);
		assertTrue(platform.listeners.isEmpty());
	}

	@Test
	void knowsAllEventsThatAreWorthIt() {
		run(steve);
		assertTrue(platform.listeners.size() > 250, platform.listeners.size() + "");
		List<Class<? extends Event>> types = platform.listeners.stream().<Class<? extends Event>>map(FakePlatform.Listening::type).toList();
		assertEquals(types.size(), types.stream().distinct().count());
		assertFalse(types.contains(ServerTickStartEvent.class), "it happens all the time");
		for (EventKind kind : EventKind.all()) assertFalse(kind.type.isAnnotationPresent(Deprecated.class), kind.type.getName());
		for (String no : List.of("PlayerHandshakeEvent", "PlayerLoginEvent", "AsyncPlayerChatEvent")) {
			assertFalse(types.stream().anyMatch(type -> type.getSimpleName().equals(no)), no + " changes how the server works when someone listens");
		}
	}

	@Test
	void whatIsNotImportedHasItsWholeName() {
		run(steve);
		steve.received.clear();
		platform.fire(new PlayerTeleportEvent(steve.player(), new Location(world.world(), 1.25, 64, -3), new Location(world.world(), 0, 0, 0)));
		assertTrue(hint(steve.received.getFirst()).contains("event.getFrom() = 1.25 64 -3 in world"), hint(steve.received.getFirst()).toString());
		assertTrue(copied(steve.received.getFirst()).startsWith("on(PlayerTeleportEvent.class, "));
		assertEquals("on(io.papermc.paper.event.block.BlockBreakBlockEvent.class, event -> {\n\t\n});",
				EventKind.of(io.papermc.paper.event.block.BlockBreakBlockEvent.class).code());
	}
}
