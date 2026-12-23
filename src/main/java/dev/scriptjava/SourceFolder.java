package dev.scriptjava;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/** A folder with .java files. It remembers how they were when they were read, and can tell which ones were saved since. */
final class SourceFolder {
	/** Enough to notice that a file was saved, without reading it. */
	record Stamp(FileTime time, long size) {}

	private final Path path;
	private final Map<ScriptFile, Stamp> read = new ConcurrentHashMap<>();

	SourceFolder(Path path) {
		this.path = path;
	}

	/** The files in it and in the folders in it, also the disabled ones, sorted by name. */
	List<ScriptFile> files() {
		if (Files.notExists(path)) return List.of();
		try (Stream<Path> files = Files.walk(path, FileVisitOption.FOLLOW_LINKS)) {
			return files.filter(file -> file.toString().endsWith(ScriptFile.EXTENSION) && !isHidden(file) && Files.isRegularFile(file))
					.map(file -> ScriptFile.of(path, file))
					.sorted(ScriptFile.BY_NAME)
					.toList();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Editors keep old copies in folders like .history. */
	private boolean isHidden(Path file) {
		return StreamSupport.stream(path.relativize(file).spliterator(), false).anyMatch(part -> part.toString().startsWith("."));
	}

	List<ScriptFile> enabledFiles() {
		return files().stream().filter(ScriptFile::enabled).toList();
	}

	ScriptFile file(String name) {
		return new ScriptFile(name, path.resolve(name + ScriptFile.EXTENSION), true);
	}

	String read(ScriptFile file) throws IOException {
		// The stamp goes first: when someone saves the file right now, it still counts as saved later.
		read.put(file, stamp(file));
		return Files.readString(file.path());
	}

	private static Stamp stamp(ScriptFile file) throws IOException {
		BasicFileAttributes attributes = Files.readAttributes(file.path(), BasicFileAttributes.class);
		return new Stamp(attributes.lastModifiedTime(), attributes.size());
	}

	/** How the files that aren't disabled are now. */
	Map<ScriptFile, Stamp> look() throws IOException {
		Map<ScriptFile, Stamp> stamps = new HashMap<>();
		for (ScriptFile file : enabledFiles()) {
			try {
				stamps.put(file, stamp(file));
			} catch (NoSuchFileException ignored) {
				// Someone just deleted it.
			}
		}
		return stamps;
	}

	boolean isUpToDate(Map<ScriptFile, Stamp> now) {
		return now.keySet().containsAll(read.keySet()) && savedFiles(now).isEmpty();
	}

	/** The files that are new or different since they were read. An empty one isn't finished. */
	List<ScriptFile> savedFiles(Map<ScriptFile, Stamp> now) {
		return now.keySet().stream()
				.filter(file -> now.get(file).size() > 0 && !now.get(file).equals(read.get(file)))
				.sorted(ScriptFile.BY_NAME)
				.toList();
	}

	/** The files that were read, but that are now deleted or disabled. It only says so once. */
	List<ScriptFile> takeGoneFiles(Map<ScriptFile, Stamp> now) {
		List<ScriptFile> gone = read.keySet().stream().filter(file -> !now.containsKey(file)).sorted(ScriptFile.BY_NAME).toList();
		gone.forEach(read::remove);
		return gone;
	}
}
