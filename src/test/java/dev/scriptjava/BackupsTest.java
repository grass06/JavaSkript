package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BackupsTest {
	@TempDir
	private Path folder;

	private List<String> kept() throws IOException {
		try (Stream<Path> files = Files.list(folder.resolve("backups"))) {
			return files.map(file -> file.getFileName().toString()).sorted().toList();
		}
	}

	@Test
	void everyDayHasOne() throws IOException {
		Path file = folder.resolve("variables.yml");
		Backups backups = new Backups(folder.resolve("backups"));
		LocalDate day = LocalDate.of(2026, 12, 30);
		// There's nothing to keep yet.
		backups.keep(file, day, 3);
		for (int i = 0; i < 5; i++) {
			Files.writeString(file, "at the start of day " + i);
			backups.keep(file, day.plusDays(i), 3);
			Files.writeString(file, "later on day " + i);
			backups.keep(file, day.plusDays(i), 3);
		}
		assertEquals(List.of("variables-2027-01-01.yml", "variables-2027-01-02.yml", "variables-2027-01-03.yml"), kept());
		assertEquals("at the start of day 4", Files.readString(folder.resolve("backups/variables-2027-01-03.yml")));

		// What someone put there themselves stays.
		Files.writeString(folder.resolve("backups/variables-good.yml"), "");
		backups.keep(file, day.plusDays(9), 1);
		assertEquals(List.of("variables-2027-01-08.yml", "variables-good.yml"), kept());
		backups.keep(file, day.plusDays(10), 0);
		assertEquals(2, kept().size());
	}
}
