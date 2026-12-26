package dev.scriptjava;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Keeps how files were before someone saved them in the game. */
final class OldVersions {
	/** So many of each file. The oldest ones go. */
	private static final int MOST = 10;
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH.mm.ss");
	private static final Pattern NAME = Pattern.compile("\\d{4}-\\d\\d-\\d\\d \\d\\d\\.\\d\\d\\.\\d\\d");

	/** @param until when something else took its place */
	record Version(LocalDateTime until, Path path) {
		private static Version of(Path path) {
			return new Version(LocalDateTime.parse(withoutExtension(path), TIME), path);
		}
	}

	private final Path folder;

	OldVersions(Path folder) {
		this.folder = folder;
	}

	/** @param fileName like "games/Parkour.java". It's also the name of the folder for them */
	void keep(String fileName, String code, LocalDateTime now) throws IOException {
		Path file = folder.resolve(fileName).resolve(TIME.format(now) + fileName.substring(fileName.lastIndexOf('.')));
		// The first one of a second is the one that someone may want back.
		if (Files.exists(file)) return;
		Files.createDirectories(file.getParent());
		Files.writeString(file, code);
		List<Version> all = of(fileName);
		for (Version old : all.subList(Math.min(MOST, all.size()), all.size())) Files.delete(old.path);
	}

	/** The newest one goes first. */
	List<Version> of(String fileName) throws IOException {
		Path own = folder.resolve(fileName);
		if (Files.notExists(own)) return List.of();
		try (Stream<Path> files = Files.list(own)) {
			return files.filter(file -> NAME.matcher(withoutExtension(file)).matches())
					.map(Version::of).sorted((one, other) -> other.until.compareTo(one.until)).toList();
		}
	}

	private static String withoutExtension(Path file) {
		return file.getFileName().toString().replaceFirst("\\.\\w+$", "");
	}
}
