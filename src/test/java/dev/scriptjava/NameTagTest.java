package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.scriptjava.internal.ScriptClassLoader;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** What's above a player's head. */
class NameTagTest extends RunningScriptTest {
	private final FakeSender steve = FakeSender.player("Steve");
	private final FakeSender alex = FakeSender.player("Alex");

	@AfterEach
	void close() {
		runtime.close();
	}

	private static String mini(Component text) {
		return MiniMessage.miniMessage().serialize(text);
	}

	/** In front of the name, its color, and after it. */
	private static List<String> parts(String text) {
		NameTag tag = NameTag.of(Script.text(text.replace("<name>", NameTag.MARK)));
		return List.of(mini(tag.before()), String.valueOf(tag.color()), mini(tag.after()));
	}

	@Test
	void theNameIsSomewhereInTheText() {
		assertEquals(List.of("<red>[Admin] ", "red", ""), parts("<red>[Admin] <name>"));
		assertEquals(List.of("<gold>[</gold><red>A</red><gold>] ", "white", "<white> </white><gray>x"), parts("<gold>[<red>A</red>] <white><name> <gray>x"));
		// What's open goes on behind the name.
		assertEquals(List.of("<gold>[", "gold", "<gold>]"), parts("<gold>[<name>]"));
		assertEquals(List.of("<bold><gold>[", "gold", "<bold><gold>]"), parts("<gold><bold>[<name>]"));
		assertEquals(List.of("", "null", " hi"), parts("<name> hi"));
		assertEquals(List.of("", "null", ""), parts("<name>"));
	}

	@Test
	void theNameHasOneOfSixteenColors() {
		assertEquals("dark_red", parts("<#aa0505><name>").get(1));
		assertEquals("gray", parts("<gray>a <name>").get(1));
		// In a gradient it has the color that would be there.
		assertEquals(List.of("red", "blue"), List.of(parts("<gradient:red:blue><name>xxxxxxxxxx").get(1), parts("<gradient:red:blue>xxxxxxxxxx<name>").get(1)));
	}

	@Test
	void everyoneSeesIt() throws Throwable {
		TestScript script = start(it -> it.nameTag(steve.player(), "<red>[Admin] <white><name>"));
		assertEquals(Map.of(steve.player(), "[Admin] |white|"), platform.nameTags);
		script.nameTag(steve.player(), "<red><name> <gray>(5)");
		assertEquals(Map.of(steve.player(), "|red| (5)"), platform.nameTags);
		script.nameTag(steve.player(), "");
		assertEquals(Map.of(steve.player(), "hidden"), platform.nameTags);
		script.resetNameTag(steve.player());
		script.resetNameTag(alex.player());
		assertEquals(Map.of(), platform.nameTags);
	}

	@Test
	void theSameOneIsntSentAgain() throws Throwable {
		TestScript script = start(it -> it.nameTag(steve.player(), "<red><name>"));
		platform.nameTags.clear();
		script.nameTag(steve.player(), "<red><name>");
		assertEquals(Map.of(), platform.nameTags);
	}

	@Test
	void theNewestScriptCounts() throws Throwable {
		TestScript script = start(it -> it.nameTag(steve.player(), "<red>a <name>"));
		ScriptRuntime other = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
		start(other, it -> it.nameTag(steve.player(), "<blue>b <name>"));
		script.nameTag(steve.player(), "<red>c <name>");
		assertEquals(Map.of(steve.player(), "b |blue|"), platform.nameTags);
		other.close();
		assertEquals(Map.of(steve.player(), "c |red|"), platform.nameTags);
		runtime.close();
		assertEquals(Map.of(), platform.nameTags);
		script.nameTag(steve.player(), "<red>late <name>");
		assertEquals(Map.of(), platform.nameTags);
	}

	@Test
	void whoeverLeavesHasNone() throws Throwable {
		TestScript script = start(it -> it.nameTag(steve.player(), "<red>a <name>"));
		platform.fire(new PlayerQuitEvent(steve.player(), Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
		assertEquals(Map.of(), platform.nameTags);
		// A timer that still knows them
		steve.online = false;
		script.nameTag(steve.player(), "<red>a <name>");
		assertEquals(Map.of(), platform.nameTags);
	}

	@Test
	void theNameHasToBeThere() throws Throwable {
		start(script -> {
			for (String wrong : List.of("<red>Boss", "<name> and <name>", " ")) {
				assertEquals("There has to be one <name> in \"" + wrong + "\", because everyone always sees the player's real name there. For example"
						+ " nameTag(player, \"<red>[Admin] <name>\").",
						assertThrows(IllegalArgumentException.class, () -> script.nameTag(steve.player(), wrong)).getMessage());
			}
		});
	}
}
