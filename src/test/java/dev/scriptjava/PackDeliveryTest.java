package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.destroystokyo.paper.profile.PlayerProfile;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.event.connection.configuration.AsyncPlayerConnectionConfigureEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import net.kyori.adventure.resource.ResourcePackStatus;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** How the pack gets to the games of players. */
class PackDeliveryTest {
	private static final int GAME_PORT = 25565;

	@TempDir
	Path folder;
	private final YamlConfiguration config = new YamlConfiguration();
	private final Settings settings = new Settings(() -> config);
	private final List<String> logged = new ArrayList<>();
	private final FakeSender steve = FakeSender.player("Steve");
	private PackFolder pack;
	private WebPages pages;
	private PackDelivery delivery;

	@BeforeEach
	void setUp() throws Exception {
		pack = new PackFolder(folder, _ -> {});
		pages = new WebPages(pack, settings, GAME_PORT, logged::add);
		delivery = new PackDelivery(pack, pages, settings, logged::add);
		steve.joined = InetSocketAddress.createUnresolved("play.example.com", GAME_PORT);
		// The port of the game needs a server.
		try (ServerSocket free = new ServerSocket(0)) {
			config.set("web-port", free.getLocalPort());
		}
		settings.read();
	}

	@AfterEach
	void close() {
		pages.close();
	}

	private void picture(String name, int size) throws IOException {
		ImageIO.write(new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB), "png", folder.resolve(name).toFile());
		change();
	}

	private void change() {
		pack.read();
		pages.update();
		delivery.tellAll(List.of(steve.player()));
	}

	private String address() {
		return "http://play.example.com:" + settings.webPort() + "/script.java/" + pack.pack().hash() + ".zip";
	}

	private void join() {
		delivery.onJoin(new PlayerJoinEvent(steve.player(), Component.empty()));
	}

	private HttpResponse<byte[]> get(String path) throws Exception {
		return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + settings.webPort() + path)).build(),
				HttpResponse.BodyHandlers.ofByteArray());
	}

	@Test
	void gamesDownloadThePack() throws Exception {
		change();
		assertEquals(List.of(), steve.shown);
		picture("ruby.png", 16);
		assertEquals(List.of("pack " + address() + " It has the pictures and sounds of this server."), steve.shown);
		assertEquals(pack.pack().hash(), steve.pack.packs().getFirst().hash());
		String path = URI.create(address()).getPath();
		HttpResponse<byte[]> answer = get(path);
		assertEquals(200, answer.statusCode());
		assertEquals("application/zip", answer.headers().firstValue("content-type").orElseThrow());
		assertEquals(pack.pack().zip().length, answer.body().length);
		assertEquals(404, get("/script.java/other.zip").statusCode());
		assertEquals(404, get("/").statusCode());

		steve.answerPack(ResourcePackStatus.ACCEPTED);
		steve.answerPack(ResourcePackStatus.SUCCESSFULLY_LOADED);
		// The same again, and nothing happens.
		change();
		assertEquals(1, steve.shown.size());

		picture("ruby.png", 32);
		assertEquals("pack " + address() + " It has the pictures and sounds of this server.", steve.shown.getLast());
		assertEquals(404, get(path).statusCode());
		Files.delete(folder.resolve("ruby.png"));
		change();
		change();
		assertEquals(List.of("no pack"), steve.shown.subList(2, steve.shown.size()));
		assertEquals(List.of(), logged);
	}

	@Test
	void whoJoinsGetsItToo() throws Exception {
		delivery.onQuit(new PlayerQuitEvent(steve.player(), Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
		picture("ruby.png", 16);
		steve.shown.clear();
		join();
		assertEquals(List.of(), steve.shown);
		delivery.onQuit(new PlayerQuitEvent(steve.player(), Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
		join();
		assertEquals(1, steve.shown.size());
		config.set("pack-required", true);
		config.set("web-address", "https://packs.example.com/");
		settings.read();
		delivery.tellAll(List.of(steve.player()));
		assertEquals("pack https://packs.example.com/script.java/" + pack.pack().hash() + ".zip required It has the pictures and sounds of this server.",
				steve.shown.getLast());
	}

	/** Someone whose game is still showing the screen for joining. */
	private PlayerConfigurationConnection joining() {
		return (PlayerConfigurationConnection) Proxy.newProxyInstance(PackDeliveryTest.class.getClassLoader(),
				new Class<?>[] {PlayerConfigurationConnection.class}, (_, method, _) -> switch (method.getName()) {
					case "getVirtualHost" -> steve.joined;
					case "getAudience" -> steve.player();
					case "isConnected" -> steve.online;
					case "getProfile" -> Proxy.newProxyInstance(PackDeliveryTest.class.getClassLoader(), new Class<?>[] {PlayerProfile.class},
							(_, asked, _) -> switch (asked.getName()) {
								case "getId" -> steve.player().getUniqueId();
								case "getName" -> "Steve";
								default -> throw new UnsupportedOperationException(asked.toString());
							});
					default -> throw new UnsupportedOperationException(method.toString());
				});
	}

	private Thread configure() {
		return Thread.ofVirtual().start(() -> delivery.onConfigure(new AsyncPlayerConnectionConfigureEvent(joining())));
	}

	@Test
	void joiningWaitsForIt() throws Exception {
		assertTrue(configure().join(java.time.Duration.ofSeconds(5)), "there's no pack");
		pack.read();
		ImageIO.write(new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), "png", folder.resolve("ruby.png").toFile());
		pack.read();
		pages.update();

		Thread waiting = configure();
		long start = System.nanoTime();
		while (steve.shown.isEmpty() && System.nanoTime() - start < TimeUnit.SECONDS.toNanos(5)) Thread.sleep(5);
		assertEquals(1, steve.shown.size());
		steve.answerPack(ResourcePackStatus.ACCEPTED);
		steve.answerPack(ResourcePackStatus.DOWNLOADED);
		assertFalse(waiting.join(java.time.Duration.ofMillis(100)));
		steve.answerPack(ResourcePackStatus.SUCCESSFULLY_LOADED);
		assertTrue(waiting.join(java.time.Duration.ofSeconds(5)));
		join();
		assertEquals(1, steve.shown.size(), "it's in the game already");

		// Whoever leaves meanwhile doesn't keep a thread busy.
		waiting = configure();
		steve.online = false;
		assertTrue(waiting.join(java.time.Duration.ofSeconds(5)));
	}

	@Test
	void theConsoleSaysWhatDoesntWork() throws Exception {
		picture("ruby.png", 16);
		String address = address();
		steve.answerPack(ResourcePackStatus.DECLINED);
		assertEquals(List.of(), logged);
		steve.answerPack(ResourcePackStatus.FAILED_DOWNLOAD);
		steve.answerPack(ResourcePackStatus.FAILED_DOWNLOAD);
		assertEquals(List.of("The game of Steve can't download the resource pack from " + address
				+ ". When players can't reach that address, for example because of a proxy, change web-address or web-port in config.yml."), logged);
		steve.answerPack(ResourcePackStatus.FAILED_RELOAD);
		assertEquals("The game of Steve can't use the resource pack. The log of the game says why.", logged.getLast());

		logged.clear();
		var old = steve.pack;
		picture("ruby.png", 32);
		old.callback().packEventReceived(old.packs().getFirst().id(), ResourcePackStatus.FAILED_DOWNLOAD, steve.sender());
		assertEquals(List.of(), logged, "that one is gone");
	}

	@Test
	void anotherPortCanBeTaken() throws Exception {
		try (ServerSocket taken = new ServerSocket(0)) {
			config.set("web-port", taken.getLocalPort());
			settings.read();
			picture("ruby.png", 16);
			assertEquals(1, logged.size());
			assertTrue(logged.getFirst().startsWith("Can't open the port " + taken.getLocalPort() + " ("), logged.toString());
			assertTrue(logged.getFirst().endsWith("). Set web-port in config.yml to another one."), logged.toString());
			// Someone can stop the other program meanwhile.
			change();
			assertEquals(2, logged.size());
		}
		config.set("web-port", 0);
		settings.read();
		change();
		assertEquals("Players can't download anything from the port of the game on this server. Set web-port in config.yml to another port that they can reach.",
				logged.getLast(), "there's no server here");
	}

	@Test
	void theAddressIsTheOneTheyJoinedWith() throws Exception {
		config.set("web-port", 0);
		settings.read();
		assertEquals("http://play.example.com:25565", pages.address(steve.joined));
		assertEquals("http://play.example.com:30000", pages.address(InetSocketAddress.createUnresolved("play.example.com.", 30000)));
		assertEquals("http://10.0.0.5:25565", pages.address(InetSocketAddress.createUnresolved("10.0.0.5\0FML3\0", GAME_PORT)));
		assertEquals("http://mc7.example.com:30000", pages.address(InetSocketAddress.createUnresolved("mc7.example.com.?_o=play.example.com:25565", 30000)));
		assertEquals("http://[2001:db8::1]:25565", pages.address(InetSocketAddress.createUnresolved("2001:db8::1", GAME_PORT)));
		assertNull(pages.address(InetSocketAddress.createUnresolved("play example<", GAME_PORT)));
		assertNull(pages.address(null));
		config.set("web-port", 8080);
		settings.read();
		assertEquals("http://play.example.com:8080", pages.address(steve.joined));
		config.set("web-address", "play.example.com:25570");
		settings.read();
		assertEquals("http://play.example.com:25570", pages.address(null));
	}

	@Test
	void withoutAnAddressThereIsNoPack() throws Exception {
		steve.joined = null;
		picture("ruby.png", 16);
		change();
		assertEquals(List.of(), steve.shown);
		assertEquals(List.of("Nobody knows with which address Steve joined, so there's no resource pack for them. Set web-address in config.yml."), logged);
	}
}
