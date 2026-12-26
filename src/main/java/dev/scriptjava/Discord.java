package dev.scriptjava;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import org.bukkit.entity.Player;

/** Sends messages to one webhook of Discord: one after the other, and not faster than Discord wants. */
final class Discord {
	private static final Pattern ADDRESS = Pattern.compile("https?://[^/\\s]+/api/(v\\d+/)?webhooks/\\d+/[\\w-]+(\\?[\\w=&-]*)?");
	/** Discord doesn't take longer ones. */
	private static final int MOST_LETTERS = 2000;
	private static final int MOST_WAITING = 1000;
	private static final int TRIES = 3;
	private static final double SECONDS_BETWEEN_TRIES = 1;

	/** By their addresses. They're still needed when the script is gone, for what it said last. */
	private static final Map<String, Discord> WEBHOOKS = new ConcurrentHashMap<>();

	private record Author(String name, String picture) {
		/** Null for nobody. */
		static Author of(Player player) {
			if (player == null) return null;
			// Only those are known everywhere. Without accounts, or with other games, people have ids of another kind.
			boolean hasAccount = player.getUniqueId().version() == 4;
			String who = hasAccount ? player.getUniqueId().toString() : Script.urlEncode(player.getName());
			return new Author(player.getName(), "https://mc-heads.net/avatar/" + who);
		}
	}

	/** @param author null when it's from the server itself */
	private record Message(Author author, String text, Consumer<WebException> onError) {
		boolean canTake(Message next) {
			return Objects.equals(author, next.author) && text.length() + 1 + next.text.length() <= MOST_LETTERS;
		}

		Message and(Message next) {
			return new Message(author, text + "\n" + next.text, onError);
		}

		Message withNameInText() {
			String all = "**" + author.name + "**: " + text;
			return new Message(null, all.substring(0, Math.min(all.length(), MOST_LETTERS)), onError);
		}

		HttpRequest to(URI webhook) {
			JsonObject json = new JsonObject();
			json.addProperty("content", text);
			if (author != null) {
				json.addProperty("username", author.name);
				json.addProperty("avatar_url", author.picture);
			}
			// Nobody gets a ping, whatever players write.
			JsonObject mentions = new JsonObject();
			mentions.add("parse", new JsonArray());
			json.add("allowed_mentions", mentions);
			return Web.to(webhook).header("Content-Type", "application/json")
					.POST(HttpRequest.BodyPublishers.ofString(json.toString())).build();
		}
	}

	private final URI address;
	private final Deque<Message> waiting = new ArrayDeque<>();
	/** Null when there's nothing to send. */
	private Thread sender;

	private Discord(URI address) {
		this.address = address;
	}

	/**
	 * Can be called on every thread, and doesn't wait.
	 *
	 * @param player who it's from, null for the server
	 * @param onError gets an error on another thread
	 */
	static void send(String webhook, Player player, String text, Consumer<WebException> onError) {
		if (!ADDRESS.matcher(webhook).matches()) {
			// It could be a real one with a mistake in it. Whoever sees those can write to the channel.
			throw new IllegalArgumentException("That isn't a Discord webhook. Its address looks like https://discord.com/api/webhooks/123/abc");
		}
		Author author = Author.of(player);
		List<Message> messages = split(text).stream().map(part -> new Message(author, part, onError)).toList();
		if (!messages.isEmpty()) WEBHOOKS.computeIfAbsent(webhook, address -> new Discord(URI.create(address))).add(messages);
	}

	/** Waits until everything is sent, but not longer than this. */
	static void finish(Duration most) {
		long end = System.nanoTime() + most.toNanos();
		try {
			for (Discord webhook : WEBHOOKS.values()) {
				Thread sender = webhook.sender();
				if (sender != null) sender.join(Duration.ofNanos(Math.max(0, end - System.nanoTime())));
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	/** At the end of a line when there's one. */
	private static List<String> split(String text) {
		List<String> parts = new ArrayList<>();
		String rest = text.strip();
		while (rest.length() > MOST_LETTERS) {
			int end = rest.lastIndexOf('\n', MOST_LETTERS);
			if (end < 0) end = Character.isHighSurrogate(rest.charAt(MOST_LETTERS - 1)) ? MOST_LETTERS - 1 : MOST_LETTERS;
			parts.add(rest.substring(0, end).strip());
			rest = rest.substring(end).strip();
		}
		parts.add(rest);
		parts.removeIf(String::isEmpty);
		return parts;
	}

	private void add(List<Message> messages) {
		synchronized (this) {
			if (waiting.size() < MOST_WAITING) {
				waiting.addAll(messages);
				if (sender == null) sender = Thread.ofVirtual().start(this::sendAll);
				return;
			}
		}
		messages.getFirst().onError.accept(new WebException(MOST_WAITING + " messages wait for Discord already, so this one isn't sent.", 0));
	}

	private synchronized Thread sender() {
		return sender;
	}

	private void sendAll() {
		try {
			for (Message message = next(); message != null; message = next()) {
				try {
					send(message);
				} catch (WebException e) {
					message.onError.accept(e);
				}
			}
		} catch (InterruptedException e) {
			// Nobody does that.
		} finally {
			ended();
		}
	}

	/** Also when something unexpected went wrong, so that the next message gets a new thread. */
	private synchronized void ended() {
		if (sender == Thread.currentThread()) sender = null;
	}

	/** The next message, together with what the same one said after it. Null when there's none, and then the thread ends. */
	private synchronized Message next() {
		Message next = waiting.poll();
		if (next == null) {
			sender = null;
			return null;
		}
		while (!waiting.isEmpty() && next.canTake(waiting.peek())) next = next.and(waiting.poll());
		return next;
	}

	private void send(Message message) throws InterruptedException {
		for (int tries = 1; ; ) {
			HttpResponse<String> answer;
			try {
				answer = Web.send(message.to(address));
			} catch (WebException e) {
				if (tries++ == TRIES) throw e;
				sleep(SECONDS_BETWEEN_TRIES);
				continue;
			}
			int status = answer.statusCode();
			if (status < 300) {
				if (header(answer, "X-RateLimit-Remaining", 1) < 1) sleep(header(answer, "X-RateLimit-Reset-After", 0));
				return;
			}
			if (status == 429) {
				sleep(header(answer, "Retry-After", SECONDS_BETWEEN_TRIES));
			} else if (status >= 500 && tries++ < TRIES) {
				sleep(SECONDS_BETWEEN_TRIES);
			} else if (status == 400 && message.author != null) {
				// It doesn't like all names, like the ones with "discord" in it.
				message = message.withNameInText();
			} else {
				throw error(status, answer.body());
			}
		}
	}

	private static WebException error(int status, String answer) {
		return new WebException(status == 401 || status == 404
				? "Discord doesn't know this webhook. Maybe someone deleted it."
				: "Discord answers with error " + status + ": " + Web.reason(status, answer), status);
	}

	private static void sleep(double seconds) throws InterruptedException {
		Thread.sleep(Math.round(seconds * 1000));
	}

	/** @param usual what to use when it isn't there */
	private static double header(HttpResponse<?> answer, String name, double usual) {
		try {
			return answer.headers().firstValue(name).map(Double::parseDouble).orElse(usual);
		} catch (NumberFormatException e) {
			return usual;
		}
	}
}
