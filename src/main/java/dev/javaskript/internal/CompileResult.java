package dev.javaskript.internal;

import java.util.List;
import java.util.Map;

/** @param classes the compiled classes by name, empty when there are errors */
public record CompileResult(Map<String, byte[]> classes, List<CompileError> errors) {
	public boolean ok() {
		return errors.isEmpty();
	}
}
