package dev.scriptjava;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

/** Keeps the variables how they were at the start of every day. */
final class Backups {
	private static final String NAME = "variables-%s.yml";

	private final Path folder;

	Backups(Path folder) {
		this.folder = folder;
	}

	/**
	 * Copies the file, unless there's one of this day already. Call it before the file changes.
	 *
	 * @param most how many to keep. The oldest ones go
	 */
	void keep(Path file, LocalDate today, int most) throws IOException {
		Path copy = folder.resolve(NAME.formatted(today));
		if (most <= 0 || Files.notExists(file) || Files.exists(copy)) return;
		Files.createDirectories(folder);
		// A copy that's only half done has another name.
		Path unfinished = folder.resolve("unfinished.tmp");
		Files.copy(file, unfinished, StandardCopyOption.REPLACE_EXISTING);
		Files.move(unfinished, copy);
		List<Path> all;
		try (Stream<Path> files = Files.list(folder)) {
			all = files.filter(each -> each.getFileName().toString().matches(NAME.formatted("\\d{4}-\\d\\d-\\d\\d"))).sorted().toList();
		}
		for (Path old : all.subList(0, Math.max(0, all.size() - most))) Files.delete(old);
	}
}
