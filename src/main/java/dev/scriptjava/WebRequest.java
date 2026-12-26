package dev.scriptjava;

import dev.scriptjava.internal.PlainData;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;

/** What a script asks a website for. It's sent when the script gives it to {@code fetch}. */
public final class WebRequest {
	private final HttpRequest.Builder request;
	private String method = "GET";
	/** Text, or plain data that gets JSON. Null for nothing. */
	private Object body;

	WebRequest(String address) {
		request = Web.to(Web.address(address));
	}

	private WebRequest(WebRequest other) {
		request = other.request.copy();
		method = other.method;
		body = other.body;
	}

	/** Many websites want a key in one: {@code .header("Authorization", "Bearer " + key)}. */
	public WebRequest header(String name, String value) {
		if (value == null) throw new IllegalArgumentException("The header '" + name + "' has no value.");
		try {
			request.setHeader(name, value);
		} catch (IllegalArgumentException e) {
			// Java's own message shows the value, and that's often a secret.
			throw new IllegalArgumentException(e.getMessage().startsWith("invalid header value")
					? "The value of the header '" + name + "' has something in it that can't be sent, like a line break."
					: "There can't be a header with the name '" + name + "'.");
		}
		return this;
	}

	/**
	 * Sends something new to the website. A record, a list or a map gets JSON, like {@code Map.of("name", "Steve")}. Text is
	 * sent like it is.
	 */
	public WebRequest post(Object body) {
		return send("POST", body);
	}

	/** Like {@link #post}, for something that takes the place of what's at the address. */
	public WebRequest put(Object body) {
		return send("PUT", body);
	}

	/** Like {@link #post}, for the parts of something that change. */
	public WebRequest patch(Object body) {
		return send("PATCH", body);
	}

	/** Deletes what's at the address. */
	public WebRequest delete() {
		method = "DELETE";
		body = null;
		return this;
	}

	private WebRequest send(String method, Object body) {
		if (body == null) throw new IllegalArgumentException("There's nothing to send, because it's null.");
		try {
			this.body = PlainData.of(body, "");
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("A " + body.getClass().getSimpleName() + " can't be sent to a website. Send text, or a number,"
					+ " true/false, an enum, a time, a player, a record, or a list or map of those, and it gets JSON.");
		}
		this.method = method;
		return this;
	}

	/** Like it is now. The script can change the other one for the next time. */
	WebRequest copy() {
		return new WebRequest(this);
	}

	/** JSON takes a while the first time, so this isn't for the main thread. */
	HttpRequest build() {
		if (body == null) return request.method(method, BodyPublishers.noBody()).build();
		String text = body instanceof String written ? written : Web.json(body);
		request.method(method, BodyPublishers.ofString(text));
		if (request.build().headers().firstValue("Content-Type").isEmpty()) {
			request.header("Content-Type", Web.isJson(text) ? "application/json" : "text/plain; charset=UTF-8");
		}
		return request.build();
	}
}
