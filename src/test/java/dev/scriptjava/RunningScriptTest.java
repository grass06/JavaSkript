package dev.scriptjava;

import dev.scriptjava.internal.ScriptClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

/** For tests that need a script that runs. What it does comes from the test. */
abstract class RunningScriptTest {
	@TempDir
	Path settingsFolder;
	final FakePlatform platform = new FakePlatform();
	final List<String> heard = new ArrayList<>();
	final ErrorReporter reporter = new ErrorReporter(platform, () -> 0);
	ScriptRuntime runtime;

	RunningScriptTest() {
		Cooldown.clock = platform::currentMillis;
	}

	@BeforeEach
	void setUpRuntime() {
		runtime = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
	}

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

	/** For what comes from other threads. */
	void tickUntil(BooleanSupplier isThere) throws InterruptedException {
		while (!isThere.getAsBoolean()) {
			Thread.sleep(5);
			platform.tick(1);
		}
	}

	ScriptRuntime runtime(ScriptClassLoader loader) {
		return new ScriptRuntime("Test", "Test.java", platform, reporter, loader, new SettingsFolder(settingsFolder).of("Test"));
	}
}
