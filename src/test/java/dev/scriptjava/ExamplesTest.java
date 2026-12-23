package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.internal.CompileResult;
import dev.scriptjava.internal.ScriptCompiler;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ExamplesTest {
	@Test
	void everyExampleCompiles() throws IOException {
		Map<String, String> examples = Examples.all();
		assertTrue(examples.keySet().containsAll(List.of("Welcome", "Hello", "EveryEvent")), examples.keySet().toString());
		try (ScriptCompiler compiler = new ScriptCompiler(TestClasspath.paths())) {
			CompileResult shared = compiler.compile(Examples.shared(), Map.of());
			assertEquals(List.of(), shared.errors());
			assertTrue(shared.classes().containsKey("Coins"), shared.classes().keySet().toString());
			examples.forEach((name, code) -> assertEquals(List.of(), compiler.compile(Map.of(name, code), shared.classes()).errors(), name));
		}
	}
}
