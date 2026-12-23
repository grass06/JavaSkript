package dev.scriptjava.e2e;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Gets the newest Paper build for a Minecraft version, once. */
final class PaperDownload {
	private static final String LATEST = "https://fill.papermc.io/v3/projects/paper/versions/%s/builds/latest";

	private PaperDownload() {}

	static Path get(String version, Path cache) throws IOException, InterruptedException {
		try (HttpClient client = HttpClient.newHttpClient()) {
			String answer = get(client, LATEST.formatted(version), BodyHandlers.ofString());
			JsonObject build = JsonParser.parseString(answer).getAsJsonObject();
			JsonObject file = build.getAsJsonObject("downloads").getAsJsonObject("server:default");
			String checksum = file.getAsJsonObject("checksums").get("sha256").getAsString();

			Path jar = cache.resolve("paper-" + version + "-" + build.get("id").getAsInt() + ".jar");
			if (Files.exists(jar) && checksum.equals(checksumOf(Files.readAllBytes(jar)))) return jar;
			byte[] bytes = get(client, file.get("url").getAsString(), BodyHandlers.ofByteArray());
			if (!checksum.equals(checksumOf(bytes))) throw new IOException("The download of " + jar.getFileName() + " is damaged");
			Files.createDirectories(cache);
			return Files.write(jar, bytes);
		}
	}

	private static <T> T get(HttpClient client, String url, HttpResponse.BodyHandler<T> as) throws IOException, InterruptedException {
		HttpRequest request = HttpRequest.newBuilder(URI.create(url)).header("User-Agent", "Paper plugin end-to-end test").build();
		HttpResponse<T> response = client.send(request, as);
		if (response.statusCode() != 200) throw new IOException(url + " answered " + response.statusCode());
		return response.body();
	}

	private static String checksumOf(byte[] bytes) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
