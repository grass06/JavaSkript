package dev.scriptjava;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/** A website on this computer, that gives the answers a test wants. */
public final class TestWebsite implements AutoCloseable {
	/** @param headers names and values, one after the other */
	public record Answer(int status, String text, String... headers) {}

	/** What someone sent. */
	public record Request(String method, String path, String text, Map<String, List<String>> headers) {}

	@FunctionalInterface
	public interface Page {
		Answer answer(Request request) throws Exception;
	}

	private final HttpServer server;
	private final Map<String, Page> pages = new ConcurrentHashMap<>();
	public final List<Request> requests = new CopyOnWriteArrayList<>();

	public TestWebsite() throws IOException {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.setExecutor(Executors.newCachedThreadPool(code -> {
			Thread thread = new Thread(code, "Test website");
			thread.setDaemon(true);
			return thread;
		}));
		server.createContext("/", this::handle);
		server.start();
	}

	/** Like "http://127.0.0.1:12345/joke". */
	public String address(String path) {
		return "http://127.0.0.1:" + server.getAddress().getPort() + path;
	}

	public void page(String path, String text) {
		page(path, _ -> new Answer(200, text));
	}

	public void page(String path, Page page) {
		pages.put(path, page);
	}

	private void handle(HttpExchange exchange) throws IOException {
		try (exchange) {
			String text = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			Request request = new Request(exchange.getRequestMethod(), exchange.getRequestURI().toString(), text, Map.copyOf(exchange.getRequestHeaders()));
			requests.add(request);
			Page page = pages.getOrDefault(exchange.getRequestURI().getPath(), _ -> new Answer(404, "<html>Not here</html>"));
			Answer answer = page.answer(request);
			for (int i = 0; i < answer.headers.length; i += 2) exchange.getResponseHeaders().add(answer.headers[i], answer.headers[i + 1]);
			byte[] bytes = answer.text.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(answer.status, bytes.length == 0 ? -1 : bytes.length);
			if (bytes.length > 0) exchange.getResponseBody().write(bytes);
		} catch (IOException e) {
			throw e;
		} catch (Exception e) {
			throw new IOException(e);
		}
	}

	@Override
	public void close() {
		server.stop(0);
	}
}
