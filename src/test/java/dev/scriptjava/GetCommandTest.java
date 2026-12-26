package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.internal.ScriptCompiler;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GetCommandTest {
	private static final ScriptCompiler COMPILER = new ScriptCompiler(TestClasspath.paths());
	private static final String SHOP = "public class Shop extends Script { public void load() { command(\"shop\", (sender, args) -> {}); } }";

	@TempDir
	private Path folder;
	@TempDir
	private Path sharedFolder;
	@TempDir
	private Path settingsFolder;
	private final FakePlatform platform = new FakePlatform();
	private final FakeSender steve = FakeSender.player("Steve");
	private ScriptManager manager;
	private GetCommand command;
	private TestWebsite website;

	@BeforeEach
	void setUp() throws IOException {
		manager = new ScriptManager(folder, sharedFolder, settingsFolder, COMPILER, platform, new ErrorReporter(platform, () -> 0),
				getClass().getClassLoader(), ScriptFolderTest.noLibraries(platform));
		command = new GetCommand(manager, platform);
		website = new TestWebsite();
	}

	@AfterEach
	void tearDown() {
		website.close();
		manager.unloadAll();
	}

	@AfterAll
	static void close() {
		COMPILER.close();
	}

	@Test
	void savesAScriptThatDoesNotRunYet() throws IOException {
		website.page("/shop", SHOP);
		get(website.address("/shop"));
		assertEquals(List.of("Asking 127.0.0.1...", "Shop is in scripts/-Shop.java now. It's disabled, so it doesn't run yet.",
				"A script can do anything on the server's computer, so read it before you turn it on.", "Click here to read it.",
				"Click here to turn it on."), steve.messages());
		assertEquals(SHOP, Files.readString(folder.resolve("-Shop.java")));
		assertEquals("run_command /script edit Shop", click(steve.received.get(3)));
		assertEquals("suggest_command /script enable Shop", click(steve.received.get(4)));
		assertFalse(manager.isLoaded("Shop"));
		manager.enable("Shop", steve.sender());
		assertTrue(manager.isLoaded("Shop"));

		// The console can't click.
		FakeSender console = FakeSender.console();
		website.page("/other", SHOP.replace("Shop", "Other"));
		command.run(website.address("/other"), console.sender());
		assertEquals("A script can do anything on the server's computer, so read it before you turn it on with /script enable Other.",
				console.messages().getLast());
	}

	private static String click(Component text) {
		return text.clickEvent().action() + " " + ((ClickEvent.Payload.Text) text.clickEvent().payload()).value();
	}

	@Test
	void keepsWhatIsThere() throws IOException {
		Files.writeString(folder.resolve("shop.java"), "mine");
		website.page("/shop", SHOP);
		get(website.address("/shop"));
		assertEquals("There's a script called shop already.", steve.messages().getLast());
		assertEquals("mine", Files.readString(folder.resolve("shop.java")));
		assertFalse(Files.exists(folder.resolve("-Shop.java")));
	}

	@Test
	void saysWhatIsWrong() {
		website.page("/page", "\n<!DOCTYPE html><html>class Shop extends Script</html>");
		website.page("/plugin", "public class Shop extends JavaPlugin {}");
		website.page("/comment", "// class Shop extends Script\n/* class Shop\n extends Script */ class Other {}");
		get("");
		get("Shop");
		get("http://example.com/Shop.java");
		get("https://exa mple.com");
		get("https://exa{mple.com");
		assertEquals(List.of("From where? Use /script get <link>. The link has to start with https://.",
				"'Shop' isn't a link. It has to start with https://.",
				"Links have to start with https://. With http://, others can change the script on its way to you.",
				"'https://exa mple.com' isn't a link. It has to start with https://.",
				"'https://exa{mple.com' isn't a link. It has to start with https://."), steve.messages());
		assertEquals("That's a web page with more than a script on it. Look for a button like \"Raw\" there, and use the link of that.", answer("/page"));
		String nothing = "There's no script behind this link. A script has a class that extends Script.";
		assertEquals(nothing, answer("/plugin"));
		assertEquals(nothing, answer("/comment"));
		assertEquals("127.0.0.1 answers with error 404: there's nothing at this address.", answer("/gone"));
		assertEquals(List.of(), manager.scan());
	}

	private String answer(String page) {
		get(website.address(page));
		return steve.messages().getLast();
	}

	private void get(String link) {
		command.run(link, steve.sender());
	}

	@Test
	void findsTheClass() {
		assertEquals("Shop", GetCommand.className("import x.Y;\n/** class A extends Script */\nfinal class Shop extends Script implements Y {}"));
		assertEquals("Shop", GetCommand.className("class Helper {}\nclass Shop\n\textends dev.scriptjava.Script {}"));
		assertEquals("Shop", GetCommand.className("class Page { String site = \"https://x.y\"; }\nclass Shop extends Script {}"));
		assertEquals(null, GetCommand.className("class Shop extends Scripts {}"));
	}

	/** People copy the link of the page that they see. */
	@Test
	void knowsWhereSitesHaveTheCode() {
		assertEquals("https://raw.githubusercontent.com/me/scripts/main/my%20games/Shop.java",
				GetCommand.codeAt("https://github.com/me/scripts/blob/main/my%20games/Shop.java#L3-L5"));
		assertEquals("https://raw.githubusercontent.com/me/scripts/main/Shop.java", GetCommand.codeAt("https://github.com/me/scripts/blob/main/Shop.java?plain=1"));
		assertEquals("https://gist.github.com/me/0a1b2c/raw", GetCommand.codeAt("https://gist.github.com/me/0a1b2c"));
		assertEquals("https://gist.github.com/me/0a1b2c/raw", GetCommand.codeAt("https://gist.github.com/me/0a1b2c/#file-shop-java"));
		assertEquals("https://gitlab.com/me/group/scripts/-/raw/main/Shop.java", GetCommand.codeAt("https://gitlab.com/me/group/scripts/-/blob/main/Shop.java"));
		assertEquals("https://pastebin.com/raw/AbC123", GetCommand.codeAt("https://pastebin.com/AbC123"));
		assertEquals("https://pastebin.com/raw/AbC123", GetCommand.codeAt("https://www.pastebin.com/AbC123/"));
		assertEquals("https://api.pastes.dev/AbC123", GetCommand.codeAt("https://pastes.dev/AbC123"));
		for (String code : List.of("https://pastebin.com/raw/AbC123", "https://raw.githubusercontent.com/me/scripts/main/Shop.java",
				"https://gist.github.com/me/0a1b2c/raw", "https://example.com/Shop.java?key=1")) assertEquals(code, GetCommand.codeAt(code));
	}
}
