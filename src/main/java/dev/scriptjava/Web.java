package dev.scriptjava;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.Strictness;
import com.google.gson.ToNumberPolicy;
import dev.scriptjava.internal.TypedValue;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.channels.UnresolvedAddressException;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Talks to websites. The thread waits until they answer, so it can't be the main one. */
final class Web {
	private static final Duration CONNECT_TIME = Duration.ofSeconds(10);
	private static final long SECONDS = 60;
	private static final long MOST_BYTES = 50_000_000;
	/** So much of an answer fits in an error. */
	private static final int SHOWN_LETTERS = 200;

	/** It takes a while to make these, so the main thread shouldn't be the first one that needs them. */
	private static final class Tools {
		static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT)
				.setObjectToNumberStrategy(ToNumberPolicy.LONG_OR_DOUBLE).serializeNulls().disableHtmlEscaping().create();
		static final HttpClient CLIENT = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
				.followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(CONNECT_TIME).build();
	}

	private Web() {}

	/** Text of a script as an address. */
	static URI address(String text) {
		try {
			URI address = new URI(text);
			if (address.getHost() != null && address.getScheme().matches("(?i)https?")) return address;
		} catch (URISyntaxException e) {
			if (text.matches("(?i)https?://.+") && e.getIndex() >= 0 && e.getIndex() < text.length()) {
				throw new IllegalArgumentException("'" + text + "' can't have '" + text.charAt(e.getIndex())
						+ "' in it. Put urlEncode(...) around the part that can be any text.");
			}
		}
		throw new IllegalArgumentException("'" + text + "' isn't the address of a website. It has to start with https://");
	}

	/** To look at an address. Many websites want to know who's there. */
	static HttpRequest.Builder to(URI address) {
		return HttpRequest.newBuilder(address).header("User-Agent", "script.java");
	}

	/** @throws WebException also when the website answers with an error */
	static String text(HttpRequest request) throws InterruptedException {
		HttpResponse<String> answer = send(request);
		int status = answer.statusCode();
		if (status >= 400) {
			throw new WebException(request.uri().getHost() + " answers with error " + status + ": " + reason(status, answer.body()), status);
		}
		return answer.body();
	}

	static HttpResponse<String> send(HttpRequest request) throws InterruptedException {
		String host = request.uri().getHost();
		CompletableFuture<HttpResponse<String>> answer = Tools.CLIENT.sendAsync(request, BodyHandlers.limiting(BodyHandlers.ofString(), MOST_BYTES));
		try {
			return answer.get(SECONDS, TimeUnit.SECONDS);
		} catch (TimeoutException e) {
			throw new WebException(host + " takes too long to answer.", 0);
		} catch (ExecutionException e) {
			throw new WebException(noAnswer(host, e.getCause()), 0);
		} finally {
			// Only does something when it isn't done yet.
			answer.cancel(true);
		}
	}

	private static String noAnswer(String host, Throwable error) {
		for (Throwable cause = error; cause != null; cause = cause.getCause()) {
			if (cause instanceof UnresolvedAddressException) return "There's no website called " + host + ".";
		}
		return host + " doesn't answer" + (error.getMessage() == null ? "." : ": " + error.getMessage());
	}

	/** Many websites say it themselves. */
	static String reason(int status, String answer) {
		if (!answer.isBlank() && !answer.stripLeading().startsWith("<")) return start(answer);
		return switch (status) {
			case 401, 403 -> "we aren't allowed to do this.";
			case 404 -> "there's nothing at this address.";
			case 429 -> "we ask too often.";
			default -> status >= 500 ? "it has a problem itself." : "it doesn't understand what we want.";
		};
	}

	private static String start(String text) {
		String line = text.strip().replaceAll("\\s*\\R\\s*", " ");
		return line.length() <= SHOWN_LETTERS ? line : line.substring(0, SHOWN_LETTERS) + "...";
	}

	/** @param plain what PlainData makes */
	static String json(Object plain) {
		return Tools.JSON.toJson(plain);
	}

	/** Only for whole things and lists. Every number is JSON too. */
	static boolean isJson(String text) {
		if (!text.stripLeading().startsWith("{") && !text.stripLeading().startsWith("[")) return false;
		try {
			Tools.JSON.fromJson(text, Object.class);
			return true;
		} catch (JsonParseException e) {
			return false;
		}
	}

	/** Turns JSON into what the script wants, like a record. */
	@SuppressWarnings("unchecked")
	static <T> T read(String answer, Class<T> type, String host) {
		if (type == String.class) return (T) answer;
		Object value;
		try {
			value = Tools.JSON.fromJson(answer, Object.class);
		} catch (JsonParseException e) {
			throw new WebException("The answer of " + host + " isn't JSON. It starts with " + start(answer.strip().lines().findFirst().orElse("nothing")), 0);
		}
		return (T) TypedValue.ofAnswer(host).to(type, value);
	}
}
