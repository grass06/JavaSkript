package dev.scriptjava;

import dev.scriptjava.internal.ScriptClassLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** For tests that need a script that runs. What it does comes from the test. */
abstract class RunningScriptTest {
	final FakePlatform platform = new FakePlatform();
	final List<String> heard = new ArrayList<>();
	private final ErrorReporter reporter = new ErrorReporter(platform, () -> 0);
	final ScriptRuntime runtime = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));

	static class TestScript extends Script {
		static Consumer<TestScript> onLoad;
		static Runnable onUnload;

		@Override
		public void load() {
			onLoad.accept(this);
		}

		@Override
		public void unload() {
			onUnload.run();
		}
	}

	TestScript start(Consumer<TestScript> onLoad) throws Throwable {
		return start(runtime, onLoad);
	}

	static TestScript start(ScriptRuntime runtime, Consumer<TestScript> onLoad) throws Throwable {
		TestScript.onLoad = onLoad;
		TestScript.onUnload = () -> {};
		return (TestScript) runtime.start(TestScript.class);
	}

	ScriptRuntime runtime(ScriptClassLoader loader) {
		return new ScriptRuntime("Test", "Test.java", platform, reporter, loader);
	}
}
