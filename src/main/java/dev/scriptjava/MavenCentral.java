package dev.scriptjava;

import io.papermc.paper.plugin.loader.library.LibraryLoadingException;
import io.papermc.paper.plugin.loader.library.impl.MavenLibraryResolver;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.graph.Dependency;
import org.eclipse.aether.repository.RemoteRepository;
import org.eclipse.aether.transfer.ArtifactNotFoundException;

/** Where almost every library for Java is. The server keeps what it downloaded, like it does for plugins. */
final class MavenCentral {
	private MavenCentral() {}

	/** @param names like "net.objecthunter:exp4j:0.4.8" */
	static List<Path> get(List<String> names) throws IOException {
		MavenLibraryResolver resolver = new MavenLibraryResolver();
		resolver.addRepository(new RemoteRepository.Builder("central", "default", MavenLibraryResolver.MAVEN_CENTRAL_DEFAULT_MIRROR).build());
		for (String name : names) {
			if (!name.matches("[^:\\s]+(?::[^:\\s]+){2,4}")) throw new IOException("write it like net.objecthunter:exp4j:0.4.8");
			resolver.addDependency(new Dependency(new DefaultArtifact(name), null));
		}
		List<Path> jars = new ArrayList<>();
		try {
			resolver.register(jars::add);
		} catch (LibraryLoadingException e) {
			String why = e.getMessage();
			for (Throwable reason = e.getCause(); reason != null; reason = reason.getCause()) {
				why = reason.getMessage();
				if (reason instanceof ArtifactNotFoundException missing) why = missing.getArtifact() + " isn't on Maven Central";
			}
			throw new IOException(why, e);
		}
		return jars;
	}
}
