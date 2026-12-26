package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Messages to Discord. The one here only exists on this computer. */
@Timeout(30)
class DiscordTest extends RunningScriptTest {
	private static final TestWebsite.Answer DONE = new TestWebsite.Answer(204, "");
	private static int webhooks;

	private final FakeSender steve = FakeSender.player("Steve");
	private TestWebsite discord;
	private String path;
	private String webhook;

	@BeforeEach
	void open() throws Exception {
		discord = new TestWebsite();
		path = "/api/webhooks/" + ++webhooks + "/se-cret_";
		webhook = discord.address(path);
		discord.page(path, _ -> DONE);
	}

	@AfterEach
	void close() throws Exception {
		runtime.close();
		Discord.finish(Duration.ofSeconds(5));
		discord.close();
	}

	private JsonObject sent(int index) {
		return JsonParser.parseString(discord.requests.get(index).text()).getAsJsonObject();
	}

	private List<String> texts() {
		return discord.requests.stream().map(request -> JsonParser.parseString(request.text()).getAsJsonObject().get("content").getAsString()).toList();
	}

	@Test
	void aMessageGoesToDiscord() throws Throwable {
		start(script -> script.discord(webhook, "Héllo **there**, @everyone"));
		Discord.finish(Duration.ofSeconds(5));
		assertEquals(List.of("Héllo **there**, @everyone"), texts());
		assertEquals("POST", discord.requests.getFirst().method());
		assertEquals(List.of("application/json"), discord.requests.getFirst().headers().get("Content-type"));
		// Nobody gets a ping, whatever players write.
		assertEquals("{\"parse\":[]}", sent(0).get("allowed_mentions").toString());
		assertFalse(sent(0).has("username"));
		assertEquals(List.of(), platform.logged());
	}

	@Test
	void playersHaveTheirNameAndHead() throws Throwable {
		start(script -> script.discord(webhook, steve.player(), "hi"));
		Discord.finish(Duration.ofSeconds(5));
		assertEquals("Steve", sent(0).get("username").getAsString());
		assertEquals("https://mc-heads.net/avatar/" + steve.player().getUniqueId(), sent(0).get("avatar_url").getAsString());
		assertEquals("hi", sent(0).get("content").getAsString());
	}

	/** Discord doesn't like some names. */
	@Test
	void aNameThatDiscordRefusesGoesInTheText() throws Throwable {
		discord.page(path, request -> request.text().contains("username") ? new TestWebsite.Answer(400, "{\"username\": [\"no\"]}") : DONE);
		start(script -> script.discord(webhook, steve.player(), "hi"));
		Discord.finish(Duration.ofSeconds(5));
		assertEquals(2, discord.requests.size());
		assertEquals("**Steve**: hi", sent(1).get("content").getAsString());
		assertEquals(List.of(), platform.logged());
	}

	@Test
	void theyKeepTheirOrderAndGoTogether() throws Throwable {
		CountDownLatch mayAnswer = new CountDownLatch(1);
		CountDownLatch asked = new CountDownLatch(1);
		discord.page(path, _ -> {
			asked.countDown();
			mayAnswer.await();
			return DONE;
		});
		start(script -> {
			script.discord(webhook, "1");
			await(asked);
			script.discord(webhook, "2");
			script.discord(webhook, "3");
			script.discord(webhook, steve.player(), "4");
			script.discord(webhook, steve.player(), "5");
			script.discord(webhook, "6");
			script.discord(webhook, " ");
		});
		mayAnswer.countDown();
		Discord.finish(Duration.ofSeconds(5));
		assertEquals(List.of("1", "2\n3", "4\n5", "6"), texts());
	}

	private static void await(CountDownLatch latch) {
		try {
			latch.await();
		} catch (InterruptedException e) {
			throw new IllegalStateException(e);
		}
	}

	@Test
	void longMessagesAreSplit() throws Throwable {
		start(script -> script.discord(webhook, "a".repeat(1500) + "\n" + "b".repeat(1500) + "c".repeat(3000)));
		Discord.finish(Duration.ofSeconds(5));
		assertEquals(List.of("a".repeat(1500), "b".repeat(1500) + "c".repeat(500), "c".repeat(2000), "c".repeat(500)), texts());
	}

	@Test
	void itWaitsWhenDiscordSaysSo() throws Throwable {
		discord.page(path, _ -> discord.requests.size() == 1 ? new TestWebsite.Answer(429, "{}", "Retry-After", "0.3")
				: new TestWebsite.Answer(204, "", "X-RateLimit-Remaining", "0", "X-RateLimit-Reset-After", "0.4"));
		long start = System.nanoTime();
		start(script -> {
			script.discord(webhook, steve.player(), "1");
			script.discord(webhook, "2");
		});
		Discord.finish(Duration.ofSeconds(5));
		assertEquals(List.of("1", "1", "2"), texts());
		long millis = (System.nanoTime() - start) / 1_000_000;
		assertTrue(millis >= 700, millis + " ms");
		assertEquals(List.of(), platform.logged());
	}

	@Test
	void errorsSayWhichLineButNotTheWebhook() throws Throwable {
		discord.page(path, _ -> new TestWebsite.Answer(404, "{\"message\": \"Unknown Webhook\", \"code\": 10015}"));
		TestScript script = start(it -> it.discord(webhook, "hi"));
		Discord.finish(Duration.ofSeconds(5));
		assertEquals(List.of("Error in Test.java (discord): WebException: Discord doesn't know this webhook. Maybe someone deleted it."),
				platform.logged());
		Throwable error = platform.logs.getFirst().error();
		assertTrue(List.of(error.getStackTrace()).stream().anyMatch(line -> line.getMethodName().contains("errorsSayWhichLine")), error.toString());
		for (String wrong : List.of("", "https://discord.com/channels/1/2", "https://discord.com/api/webhooks/12/", "x" + webhook)) {
			assertEquals("That isn't a Discord webhook. Its address looks like https://discord.com/api/webhooks/123/abc",
					assertThrows(IllegalArgumentException.class, () -> script.discord(wrong, "hi")).getMessage());
		}
	}

	@Test
	void itTriesAgainWhenDiscordHasAProblem() throws Throwable {
		discord.page(path, _ -> discord.requests.size() < 3 ? new TestWebsite.Answer(502, "<html>") : DONE);
		start(script -> script.discord(webhook, "hi"));
		Discord.finish(Duration.ofSeconds(5));
		assertEquals(List.of("hi", "hi", "hi"), texts());
		assertEquals(List.of(), platform.logged());
	}

	/** What unload() says still has to arrive when the server stops. */
	@Test
	void theyAreSentAfterTheScriptEnded() throws Throwable {
		TestScript script = start(_ -> {});
		TestScript.onUnload = () -> script.discord(webhook, "bye");
		runtime.close();
		Discord.finish(Duration.ofSeconds(5));
		assertEquals(List.of("bye"), texts());
	}
}
