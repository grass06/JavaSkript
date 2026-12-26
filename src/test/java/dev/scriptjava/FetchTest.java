package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.ServerSocket;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Text from websites. */
@Timeout(30)
class FetchTest extends RunningScriptTest {
	record Weather(String city, Now now, List<Integer> hours) {}

	record Now(double degrees, boolean rain, long measured, String nothing) {}

	record Score(UUID id, String name, int points, List<String> badges, String nothing) {}

	private TestWebsite website;

	@BeforeEach
	void open() throws Exception {
		website = new TestWebsite();
	}

	@AfterEach
	void close() {
		runtime.close();
		website.close();
	}

	@Test
	void aWebsiteGivesText() throws Throwable {
		website.page("/zen", "Kéep it simple");
		start(script -> script.fetch(website.address("/zen"), text -> {
			assertTrue(platform.isMainThread());
			heard.add(text);
		}));
		assertEquals(List.of(), heard);
		tickUntil(() -> !heard.isEmpty());
		assertEquals(List.of("Kéep it simple"), heard);
		assertEquals("GET", website.requests.getFirst().method());
		assertEquals(List.of("script.java"), website.requests.getFirst().headers().get("User-agent"));
		assertEquals(List.of(), platform.logged());
	}

	@Test
	void itFollowsWhereAWebsiteSends() throws Throwable {
		website.page("/new", "moved");
		website.page("/old", _ -> new TestWebsite.Answer(302, "", "Location", "/new"));
		start(script -> script.fetch(website.address("/old"), heard::add));
		tickUntil(() -> !heard.isEmpty());
		assertEquals(List.of("moved"), heard);
	}

	@Test
	void jsonBecomesARecord() throws Throwable {
		String berlin = "{\"city\": \"Berlin\", \"now\": {\"degrees\": 3, \"rain\": true, \"measured\": 1766620800000}, \"hours\": [1, 2.0], \"more\": {}}";
		website.page("/weather", berlin);
		website.page("/all", "[" + berlin + ", " + berlin.replace("Berlin", "Rome") + "]");
		TestScript script = start(it -> it.fetch(website.address("/weather"), Weather.class, weather -> heard.add(weather.toString())));
		tickUntil(() -> !heard.isEmpty());
		assertEquals("Weather[city=Berlin, now=Now[degrees=3.0, rain=true, measured=1766620800000, nothing=null], hours=[1, 2]]", heard.getFirst());
		script.fetch(website.address("/all"), Weather[].class, all -> heard.add(all.length + " " + all[1].city()));
		script.fetch(website.address("/weather"), Map.class, all -> heard.add("" + all.get("city") + all.get("hours")));
		tickUntil(() -> heard.size() == 3);
		assertTrue(heard.contains("2 Rome"), heard.toString());
		assertTrue(heard.contains("Berlin[1, 2.0]"), heard.toString());
	}

	private void assertFails(String message, TaskCallback code) throws Throwable {
		int before = platform.logs.size();
		code.run();
		tickUntil(() -> platform.logs.size() > before);
		assertEquals("Error in Test.java (fetch): " + message, platform.logged().getLast());
		// Errors with the same place and type only show once in a while.
		reporter.forget("Test.java");
	}

	@Test
	void errorsSayWhatsWrong() throws Throwable {
		TestScript script = start(_ -> {});
		website.page("/error", _ -> new TestWebsite.Answer(500, ""));
		website.page("/key", _ -> new TestWebsite.Answer(403, "{\"cause\":\n \"Wrong key\"}"));
		website.page("/text", "<!DOCTYPE html>\n<html>Hello</html>");
		website.page("/list", "[1]");
		TextCallback never = _ -> heard.add("never");
		assertFails("WebException: 127.0.0.1 answers with error 404: there's nothing at this address.",
				() -> script.fetch(website.address("/nothing"), never));
		assertFails("WebException: 127.0.0.1 answers with error 500: it has a problem itself.",
				() -> script.fetch(website.address("/error"), never));
		assertFails("WebException: 127.0.0.1 answers with error 403: {\"cause\": \"Wrong key\"}",
				() -> script.fetch(website.address("/key"), never));
		assertFails("WebException: The answer of 127.0.0.1 isn't JSON. It starts with <!DOCTYPE html>",
				() -> script.fetch(website.address("/text"), Weather.class, _ -> heard.add("never")));
		assertFails("IllegalStateException: The answer of 127.0.0.1 holds a list, not a Weather.",
				() -> script.fetch(website.address("/list"), Weather.class, _ -> heard.add("never")));
		int free;
		try (ServerSocket socket = new ServerSocket(0)) {
			free = socket.getLocalPort();
		}
		assertFails("WebException: localhost doesn't answer.", () -> script.fetch("http://localhost:" + free + "/", never));
		assertFails("WebException: There's no website called nothing.invalid.", () -> script.fetch("https://nothing.invalid/", never));
		assertEquals(List.of(), heard);
	}

	@Test
	void wrongAddressesAreExplained() throws Throwable {
		start(script -> {
			TextCallback never = _ -> heard.add("never");
			assertMistake("'example.com' isn't the address of a website. It has to start with https://", () -> script.fetch("example.com", never));
			assertMistake("'https://' isn't the address of a website. It has to start with https://", () -> script.fetch("https://", never));
			assertMistake("'ftp://example.com/' isn't the address of a website. It has to start with https://",
					() -> script.fetch("ftp://example.com/", never));
			assertMistake("'https://example.com/?q=a b' can't have ' ' in it. Put urlEncode(...) around the part that can be any text.",
					() -> script.fetch("https://example.com/?q=a b", never));
			assertEquals("a%20b%26c%2F%C3%A9", Script.urlEncode("a b&c/é"));
		});
	}

	private static void assertMistake(String message, Runnable wrong) {
		assertEquals(message, assertThrows(IllegalArgumentException.class, wrong::run).getMessage());
	}

	@Test
	void scriptsCanHandleErrorsThemselves() throws Throwable {
		start(script -> {
			script.fetch(website.address("/nothing"), text -> heard.add(text)).onError(error -> heard.add("error " + error.status()));
			script.fetch("https://nothing.invalid/", text -> heard.add(text)).onError(error -> heard.add("error " + error.status()));
		});
		tickUntil(() -> heard.size() == 2);
		assertEquals(List.of("error 0", "error 404"), heard.stream().sorted().toList());
		assertEquals(List.of(), platform.logged());
	}

	private void showsRequestsAt(String path) {
		website.page(path, request -> new TestWebsite.Answer(201,
				request.method() + " " + request.headers().get("Content-type") + " " + request.text()));
	}

	@Test
	void requestsSendThingsAsJson() throws Throwable {
		showsRequestsAt("/scores");
		start(script -> script.fetch(Script.request(website.address("/scores")).header("Authorization", "Bearer 123")
				.post(new Score(new UUID(1, 2), "Stéve", 10, List.of("<first>", "a&b"), null)), heard::add));
		tickUntil(() -> !heard.isEmpty());
		assertEquals(List.of("POST [application/json] {\"id\":\"00000000-0000-0001-0000-000000000002\",\"name\":\"Stéve\","
				+ "\"points\":10,\"badges\":[\"<first>\",\"a&b\"]}"), heard);
		Map<String, List<String>> headers = website.requests.getFirst().headers();
		assertEquals(List.of("Bearer 123"), headers.get("Authorization"));
		assertEquals(List.of("script.java"), headers.get("User-agent"));
		assertEquals(List.of(), platform.logged());
	}

	@Test
	void textIsSentLikeItIs() throws Throwable {
		showsRequestsAt("/text");
		String address = website.address("/text");
		TestScript script = start(it -> it.steps(() -> {
			heard.add(it.fetch(Script.request(address).post("Hello é")));
			heard.add(it.fetch(Script.request(address).post(" {\"a\": 1}")));
			heard.add(it.fetch(Script.request(address).post("{a}")));
			heard.add(it.fetch(Script.request(address).post("a=1&b=2").header("Content-Type", "application/x-www-form-urlencoded")));
			heard.add(it.fetch(Script.request(address).header("content-type", "text/csv").post(List.of(1, 2.5, true))));
			heard.add(it.fetch(Script.request(address).post(Collections.singletonMap("rank", null))));
		}));
		tickUntil(() -> heard.size() == 6);
		assertEquals(List.of("POST [text/plain; charset=UTF-8] Hello é",
				"POST [application/json]  {\"a\": 1}",
				"POST [text/plain; charset=UTF-8] {a}",
				"POST [application/x-www-form-urlencoded] a=1&b=2",
				"POST [text/csv] [1,2.5,true]",
				"POST [application/json] {\"rank\":null}"), heard);
	}

	@Test
	void thereAreOtherKindsOfRequests() throws Throwable {
		showsRequestsAt("/ban");
		String address = website.address("/ban");
		start(script -> script.steps(() -> {
			heard.add(script.fetch(Script.request(address).put(Map.of("until", 5))));
			heard.add(script.fetch(Script.request(address).patch(Map.of("until", 6))));
			heard.add(script.fetch(Script.request(address).delete()));
			heard.add(script.fetch(Script.request(address).header("User-Agent", "my server")));
			heard.add("" + script.fetch(Script.request(website.address("/number")).header("Key", "1"), Integer.class));
		}));
		website.page("/number", request -> new TestWebsite.Answer(200, request.headers().get("Key").getFirst()));
		tickUntil(() -> heard.size() == 5);
		assertEquals(List.of("PUT [application/json] {\"until\":5}", "PATCH [application/json] {\"until\":6}", "DELETE null ", "GET null ", "1"), heard);
		assertEquals(List.of("my server"), website.requests.get(3).headers().get("User-agent"));
	}

	/** So that a script can keep one, and change it a bit each time. */
	@Test
	void aRequestCanBeUsedAgain() throws Throwable {
		website.page("/count", request -> new TestWebsite.Answer(200, request.text() + request.headers().get("Key")));
		start(script -> {
			WebRequest request = Script.request(website.address("/count")).header("Key", "a");
			for (int i = 1; i <= 3; i++) script.fetch(request.post(i), heard::add);
			request.header("Key", "b");
		});
		tickUntil(() -> heard.size() == 3);
		assertEquals(List.of("1[a]", "2[a]", "3[a]"), heard.stream().sorted().toList());
	}

	@Test
	void wrongRequestsAreExplained() {
		WebRequest request = Script.request("https://example.com/");
		assertMistake("A Random can't be sent to a website. Send text, or a number, true/false, an enum, a time, a player, a record,"
				+ " or a list or map of those, and it gets JSON.", () -> request.post(new Random()));
		assertMistake("There's nothing to send, because it's null.", () -> request.put(null));
		assertMistake("'example.com' isn't the address of a website. It has to start with https://", () -> Script.request("example.com"));
		assertMistake("There can't be a header with the name 'my key'.", () -> request.header("my key", "1"));
		assertMistake("There can't be a header with the name 'Host'.", () -> request.header("Host", "a"));
		assertMistake("The value of the header 'Key' has something in it that can't be sent, like a line break.", () -> request.header("Key", "1\n2"));
		assertMistake("The header 'Key' has no value.", () -> request.header("Key", null));
	}

	@Test
	void theWayBackIsCutWhenTheScriptEnds() throws Throwable {
		CountDownLatch mayAnswer = new CountDownLatch(1);
		website.page("/slow", _ -> {
			mayAnswer.await();
			return new TestWebsite.Answer(200, "late");
		});
		Task[] requests = {null, null};
		start(script -> {
			requests[0] = script.fetch(website.address("/slow"), heard::add);
			requests[1] = script.fetch(website.address("/slow"), heard::add);
		});
		assertFalse(requests[0].isCancelled());
		requests[0].cancel();
		assertTrue(requests[0].isCancelled());
		runtime.close();
		assertTrue(requests[1].isCancelled());
		mayAnswer.countDown();
		for (int i = 0; i < 20; i++) {
			Thread.sleep(5);
			platform.tick(1);
		}
		assertEquals(List.of(), heard);
		assertEquals(List.of(), platform.logged());
	}

	/** The answer is there already, but the main thread didn't get to it yet. */
	@Test
	void cancellingWorksUntilTheLastMoment() throws Throwable {
		website.page("/zen", "simple");
		Task[] request = {null};
		start(script -> request[0] = script.fetch(website.address("/zen"), heard::add));
		tickUntilWaiting();
		request[0].cancel();
		platform.tick(5);
		assertEquals(List.of(), heard);
	}

	private void tickUntilWaiting() throws InterruptedException {
		while (platform.fromOutside.isEmpty()) Thread.sleep(5);
	}

	@Test
	void stepsWaitForTheAnswer() throws Throwable {
		website.page("/zen", "simple");
		website.page("/weather", "{\"city\": \"Rome\"}");
		start(script -> script.steps(() -> {
			heard.add("before");
			heard.add(script.fetch(website.address("/zen")));
			heard.add(script.fetch(website.address("/weather"), Weather.class).city());
			try {
				script.fetch(website.address("/nothing"));
			} catch (WebException e) {
				heard.add("error " + e.status());
			}
			script.fetch(website.address("/nothing"));
			heard.add("never");
		}));
		assertEquals(List.of("before"), heard);
		tickUntil(() -> !platform.logs.isEmpty());
		assertEquals(List.of("before", "simple", "Rome", "error 404"), heard);
		assertEquals(List.of("Error in Test.java (steps): WebException: 127.0.0.1 answers with error 404: there's nothing at this address."),
				platform.logged());
	}

	@Test
	void asyncCodeJustWaits() throws Throwable {
		website.page("/zen", "simple");
		TestScript script = start(_ -> {});
		Thread other = new Thread(() -> heard.add(script.fetch(website.address("/zen"))));
		other.start();
		other.join();
		assertEquals(List.of("simple"), heard);
		assertEquals("fetch without an answer -> only works in steps(() -> { ... }). In async(() -> { ... }) it works too.",
				assertThrows(IllegalStateException.class, () -> script.fetch(website.address("/zen"))).getMessage());
	}
}
