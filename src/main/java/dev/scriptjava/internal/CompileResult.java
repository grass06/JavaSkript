package dev.scriptjava.internal;

import java.util.List;
import java.util.Map;

/**
 * @param classes the compiled classes by name, empty when there are errors
 * @param usesLibrary whether the code needs any of the classes it could use, also when it has errors
 */
public record CompileResult(Map<String, CompiledClass> classes, List<CompileError> errors, boolean usesLibrary) {
	public boolean ok() {
		return errors.isEmpty();
	}
}
