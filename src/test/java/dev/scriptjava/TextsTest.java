package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What players read from script.java itself, in every language. */
class TextsTest extends RunningScriptTest {
	@TempDir
	private Path folder;
	private final List<String> logged = new ArrayList<>();
	private Path file;
	private TextsFile texts;

	@BeforeEach
	void open() {
		file = folder.resolve("texts.yml");
		texts = new TextsFile(file, logged::add);
	}

	@AfterEach
	void useTheUsualOnesAgain() throws IOException {
		Files.deleteIfExists(file);
		texts.read();
	}

	private static String said(Texts text, String... replaced) {
		return Script.plain(text.with(replaced));
	}

	@Test
	void theFileHasAllOfThem() throws IOException {
		texts.read();
		String written = Files.readString(file);
		assertTrue(written.startsWith("# "), written);
		assertTrue(written.contains("\ncommands:\n"), written);
		assertTrue(written.contains("\n  only-players: Only players can use <command>.\n"), written);
		assertTrue(written.contains("\n  minutes: minutes\n"), written);
		for (Texts text : Texts.values()) {
			String name = text.name().toLowerCase().replace('_', '-');
			assertTrue(written.contains("\n  " + name + ": "), name);
		}
		texts.read();
		assertEquals(written, Files.readString(file));
		assertEquals(List.of(), logged);
	}

	@Test
	void playersReadWhatsInTheFile() throws Throwable {
		Files.writeString(file, """
				# Meine Texte
				commands:
				  only-players: "<gold>Nur Spieler können <command> benutzen."
				  cooldown: <command> geht erst in <time> wieder.
				times:
				  minutes: Minuten
				  seconds: Sekunden
				  and: und
				""");
		texts.read();
		assertEquals("Nur Spieler können /home benutzen.", said(Texts.ONLY_PLAYERS, "command", "/home"));
		assertEquals(NamedTextColor.GOLD, Texts.ONLY_PLAYERS.with("command", "/home").color());
		assertEquals("Steve isn't online.", said(Texts.NOT_ONLINE, "word", "Steve"));
		assertEquals("4 Minuten und 12 Sekunden", Script.timeText(Script.seconds(252)));
		String written = Files.readString(file);
		assertTrue(written.startsWith("# Meine Texte\ncommands:\n  only-players: \"<gold>Nur"), written);
		assertTrue(written.contains("\n  not-online: <word> isn't online.\n"), written);

		start(script -> script.playerCommand("home", (player, _) -> player.getName()).cooldown(Script.minutes(5)));
		FakeSender steve = FakeSender.player("Steve");
		platform.type("home", steve);
		platform.type("home", steve);
		assertEquals(List.of("/home geht erst in 5 Minuten wieder."), steve.messages());
		FakeSender console = FakeSender.console();
		platform.type("home", console);
		assertEquals(List.of("Nur Spieler können /home benutzen."), console.messages());
	}

	@Test
	void whatSomeoneTypedHasNoColors() {
		assertEquals("<red>x isn't online.", said(Texts.NOT_ONLINE, "word", "<red>x"));
	}

	@Test
	void theLastGoodOnesStayWhenTheFileIsBroken() throws IOException {
		Files.writeString(file, "commands:\n  only-players: Nein.\n");
		texts.read();
		Files.writeString(file, "commands: [\n");
		texts.read();
		assertEquals("Nein.", said(Texts.ONLY_PLAYERS));
		assertEquals(1, logged.size());
		assertTrue(logged.getFirst().startsWith("texts.yml can't be read (line 2: "), logged.getFirst());
		assertEquals("commands: [\n", Files.readString(file));
	}

	@Test
	void savingTheFileIsEnough() throws IOException {
		texts.read();
		texts.lookForChanges();
		texts.lookForChanges();
		assertEquals(List.of(), logged);
		Files.writeString(file, Files.readString(file).replace("Only players can use <command>.", "No."));
		// Someone may still be writing it.
		texts.lookForChanges();
		assertEquals("Only players can use /x.", said(Texts.ONLY_PLAYERS, "command", "/x"));
		texts.lookForChanges();
		assertEquals("No.", said(Texts.ONLY_PLAYERS));
		assertEquals(List.of("Read texts.yml again."), logged);
		Files.delete(file);
		texts.lookForChanges();
		texts.lookForChanges();
		assertEquals("Only players can use /x.", said(Texts.ONLY_PLAYERS, "command", "/x"));
		assertTrue(Files.exists(file));
	}
}
