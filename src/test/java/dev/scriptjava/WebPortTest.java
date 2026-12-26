package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.timeout.ReadTimeoutHandler;
import java.io.IOException;
import java.net.ConnectException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Browsers get an answer on the port of the game, and games don't notice. */
class WebPortTest {
	private final List<String> game = new ArrayList<>();
	private final List<String> asked = new ArrayList<>();
	private Consumer<WebPort.Answer> later;
	private final WebPort web = new WebPort((request, answer) -> {
		asked.add(request.method() + " " + request.uri() + " " + request.content().toString(StandardCharsets.UTF_8));
		if (request.uri().equals("/later")) later = answer;
		else answer.accept(WebPort.Answer.text(200, "Hello"));
	});

	@AfterEach
	void close() {
		web.close();
	}

	/** Like a new connection to the server. */
	private EmbeddedChannel connection() {
		EmbeddedChannel channel = new EmbeddedChannel();
		channel.pipeline().addLast("timeout", new ReadTimeoutHandler(30)).addLast("game", new ChannelInboundHandlerAdapter() {
			@Override
			public void channelRead(ChannelHandlerContext context, Object message) {
				ByteBuf data = (ByteBuf) message;
				game.add(data.toString(StandardCharsets.ISO_8859_1));
				data.release();
			}

			@Override
			public void channelInactive(ChannelHandlerContext context) {
				game.add("closed");
			}
		});
		web.guard(channel);
		return channel;
	}

	private static void send(EmbeddedChannel channel, String text) {
		channel.writeInbound(Unpooled.copiedBuffer(text, StandardCharsets.ISO_8859_1));
	}

	private static String received(EmbeddedChannel channel) {
		StringBuilder all = new StringBuilder();
		for (ByteBuf part = channel.readOutbound(); part != null; part = channel.readOutbound()) all.append(part.toString(StandardCharsets.UTF_8));
		return all.toString();
	}

	@Test
	void gamesGoOnToTheGame() {
		EmbeddedChannel channel = connection();
		// It begins with a G when the address is long enough.
		send(channel, "G");
		assertEquals(List.of(), game);
		send(channel, "\0\1");
		send(channel, "GET /");
		assertEquals(List.of("G\0\1", "GET /"), game);
		assertTrue(channel.isOpen());
		assertTrue(channel.pipeline().get("timeout") != null);

		// A very old game that asks how many are online.
		game.clear();
		send(connection(), "þ\1");
		assertEquals(List.of("þ\1"), game);
		assertEquals(List.of(), asked);
	}

	@Test
	void browsersGetAnAnswer() {
		EmbeddedChannel channel = connection();
		send(channel, "GE");
		send(channel, "T /pack.zip HTTP/1.1\r\nHost: localhost\r\n");
		assertEquals(List.of(), asked);
		send(channel, "\r\n");
		assertEquals(List.of("GET /pack.zip "), asked);
		assertEquals("HTTP/1.1 200 OK\r\ncontent-type: text/plain; charset=utf-8\r\ncontent-length: 5\r\nconnection: close\r\n\r\nHello", received(channel));
		assertFalse(channel.isOpen());
		assertEquals(List.of("closed"), game);
	}

	@Test
	void theAnswerCanTakeAWhile() {
		EmbeddedChannel channel = connection();
		send(channel, "GET /later HTTP/1.1\r\n\r\n");
		assertEquals("", received(channel));
		assertTrue(channel.isOpen());
		assertNull(channel.pipeline().get("timeout"));
		later.accept(WebPort.Answer.text(404, "No"));
		channel.runPendingTasks();
		assertTrue(received(channel).startsWith("HTTP/1.1 404 Not Found\r\n"));
		assertFalse(channel.isOpen());
	}

	@Test
	void formsHaveAText() {
		send(connection(), "POST /form HTTP/1.1\r\nContent-Length: 5\r\n\r\na=b&c");
		assertEquals(List.of("POST /form a=b&c"), asked);
		EmbeddedChannel head = connection();
		send(head, "HEAD / HTTP/1.1\r\n\r\n");
		assertTrue(received(head).endsWith("content-length: 5\r\nconnection: close\r\n\r\n"));
	}

	@Test
	void nonsenseIsNoProblem() {
		EmbeddedChannel channel = connection();
		send(channel, "GET \u0001\u0001\r\n\r\n");
		assertFalse(channel.isOpen());
		EmbeddedChannel big = connection();
		send(big, "POST / HTTP/1.1\r\nContent-Length: 9000000\r\n\r\n");
		assertTrue(received(big).startsWith("HTTP/1.1 413 "));
		assertEquals(List.of(), asked);
	}

	private static int freePort() throws IOException {
		try (ServerSocket free = new ServerSocket(0)) {
			return free.getLocalPort();
		}
	}

	@Test
	void itCanHaveItsOwnPort() throws Exception {
		int port = freePort();
		web.openOwn(port);
		HttpClient client = HttpClient.newHttpClient();
		HttpResponse<String> response = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/a")).build(),
				HttpResponse.BodyHandlers.ofString());
		assertEquals("200 Hello", response.statusCode() + " " + response.body());
		try (Socket socket = new Socket("localhost", port)) {
			socket.getOutputStream().write(new byte[] {16, 0});
			assertEquals(-1, socket.getInputStream().read(), "there's no game on this port");
		} catch (IOException e) {
			// Closed too.
		}
		web.close();
		assertThrows(ConnectException.class, () -> new Socket("localhost", port));
	}
}
