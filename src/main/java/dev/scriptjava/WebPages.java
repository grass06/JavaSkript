package dev.scriptjava;

import dev.scriptjava.PackFolder.Pack;
import dev.scriptjava.WebPort.Answer;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.QueryStringDecoder;
import java.net.InetSocketAddress;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** What there is to find on the {@link WebPort}, and where. The port is only open when there's something. */
final class WebPages {
	private static final String PACK = "/" + Marks.NAMESPACE + "/";
	/** A game can send anything. */
	private static final Pattern NORMAL_NAME = Pattern.compile("[A-Za-z0-9._:-]+");
	private static final int CLOSED = -1;

	private final PackFolder folder;
	private final Settings settings;
	private final int gamePort;
	private final Consumer<String> log;
	private final WebPort port = new WebPort(this::open);
	/** Which one is open. 0 is the one of the game. */
	private int opened = CLOSED;

	WebPages(PackFolder folder, Settings settings, int gamePort, Consumer<String> log) {
		this.folder = folder;
		this.settings = settings;
		this.gamePort = gamePort;
		this.log = log;
	}

	/** Opens the port when it's needed and closes it when it isn't. Call this when something changed, on the main thread. */
	void update() {
		int wanted = folder.pack() == null ? CLOSED : settings.webPort() == gamePort ? 0 : settings.webPort();
		if (wanted == opened) return;
		close();
		try {
			if (wanted == 0) port.openOnGamePort();
			else if (wanted != CLOSED) port.openOwn(wanted);
			opened = wanted;
		} catch (ReflectiveOperationException e) {
			log.accept("Players can't download anything from the port of the game on this server. Set web-port in config.yml to another port that they can reach.");
		} catch (Exception e) {
			log.accept("Can't open the port " + wanted + " (" + Variables.reason(e) + "). Set web-port in config.yml to another one.");
		}
	}

	void close() {
		port.close();
		opened = CLOSED;
	}

	/**
	 * Where it all is for someone, like "http://play.example.com:25565".
	 *
	 * @param joined the address that they wrote in their list of servers. It may be null
	 * @return null when nobody knows it
	 */
	String address(InetSocketAddress joined) {
		String own = settings.webAddress();
		if (!own.isEmpty()) return own.contains("://") ? own : "http://" + own;
		if (joined == null) return null;
		// Some proxies and mods write more behind it, and so does the game itself since 26.4.
		String host = joined.getHostString().split("[\0?]", 2)[0];
		if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
		if (!NORMAL_NAME.matcher(host).matches()) return null;
		return "http://" + (host.contains(":") ? "[" + host + "]" : host) + ":" + (settings.webPort() == 0 ? joined.getPort() : settings.webPort());
	}

	/** The address of a resource pack. It's another one for every pack. */
	String address(InetSocketAddress joined, Pack pack) {
		String start = address(joined);
		return start == null ? null : start + PACK + pack.hash() + ".zip";
	}

	private void open(FullHttpRequest request, Consumer<Answer> answer) {
		String path = new QueryStringDecoder(request.uri()).path();
		Pack pack = folder.pack();
		if (pack != null && path.equals(PACK + pack.hash() + ".zip")) answer.accept(new Answer(200, "application/zip", pack.zip()));
		else answer.accept(Answer.text(404, "There's nothing here."));
	}
}
