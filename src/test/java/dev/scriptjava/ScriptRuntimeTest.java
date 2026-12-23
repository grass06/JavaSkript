package dev.scriptjava;

import static dev.scriptjava.Script.seconds;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.internal.CompileResult;
import dev.scriptjava.internal.ScriptClassLoader;
import dev.scriptjava.internal.ScriptCompiler;
import dev.scriptjava.internal.ScriptSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.event.EventPriority;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

class ScriptRuntimeTest {
	private static final ScriptCompiler COMPILER = new ScriptCompiler(TestClasspath.paths());

	private final FakePlatform platform = new FakePlatform();
	private final ErrorReporter reporter = new ErrorReporter(platform, () -> 0);
	private final ScriptRuntime runtime = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
	private final List<String> heard = new ArrayList<>();

	/** A script whose code comes from the test. */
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

	@AfterAll
	static void close() {
		COMPILER.close();
	}

	@Test
	void scriptsAreOnlyCreatedByThePlugin() throws Throwable {
		String message = "Scripts are started by script.java, not with new. Put this one in its own file in the scripts folder.";
		assertEquals(message, assertThrows(IllegalStateException.class, TestScript::new).getMessage());
		start(script -> assertEquals(message, assertThrows(IllegalStateException.class, TestScript::new).getMessage()));
	}

	@Test
	void eventsArriveUntilTheScriptUnloads() throws Throwable {
		start(script -> {
			script.on(TestEvent.class, EventPriority.HIGH, event -> heard.add("second " + event.text()));
			script.on(TestEvent.class, EventPriority.LOW, event -> heard.add("first " + event.text()));
		});
		platform.fire(new TestEvent("a"));
		assertEquals(List.of("first a", "second a"), heard);
		runtime.close();
		platform.fire(new TestEvent("b"));
		assertEquals(2, heard.size());
		assertEquals(List.of(), platform.listeners);
	}

	@Test
	void commandsRegisterAfterLoadWithTheirOptions() throws Throwable {
		start(script -> {
			script.command("/Spawn", (sender, args) -> heard.add(sender.getName() + String.join(",", args)))
					.aliases("Hub", "/lobby").permission("my.spawn").description("Go home").usage("/spawn <name>");
			script.command("other", (sender, args) -> {});
			assertEquals(List.of(), platform.commands);
		});
		Command spawn = platform.command("spawn");
		assertEquals(List.of("hub", "lobby"), spawn.getAliases());
		assertEquals("my.spawn", spawn.getPermission());
		assertEquals("Go home", spawn.getDescription());
		assertEquals("/spawn <name>", spawn.getUsage());
		assertEquals("/other", platform.command("other").getUsage());
		assertEquals(1, platform.refreshes);

		assertTrue(spawn.execute(FakeSender.console().sender(), "spawn", new String[] {"a", "b"}));
		assertEquals(List.of("CONSOLEa,b"), heard);

		runtime.close();
		assertEquals(List.of(), platform.commands);
		assertEquals(2, platform.refreshes);
	}

	@Test
	void badCommandNamesAreExplained() throws Throwable {
		start(script -> {
			for (String name : List.of("", "/", "pay<player>")) {
				assertEquals("'" + name + "' can't be a command name. Use one word, like \"spawn\".",
						assertThrows(IllegalArgumentException.class, () -> script.command(name, (sender, args) -> {})).getMessage());
			}
			for (String name : List.of("", "go home", "a\tb", "pay <player>")) {
				assertThrows(IllegalArgumentException.class, () -> script.command("ok", (sender, args) -> {}).aliases(name));
			}
			assertEquals("Can't read \"go home\": Put < > or [ ] around 'home'.",
					assertThrows(IllegalArgumentException.class, () -> script.command("go home", (sender, args) -> {})).getMessage());
		});
	}

	@Test
	void argumentsAreCheckedBeforeTheCodeRuns() throws Throwable {
		start(script -> {
			script.command("/Give <player> <amount>", (sender, args) -> heard.add(String.join("+", args))).aliases("g");
			script.command("say <message...>", (sender, args) -> heard.add(args[0])).usage("/say <what you want>");
			script.command("any", (sender, args) -> heard.add(args.length + " words"));
		});
		FakeSender steve = FakeSender.player("Steve");
		platform.online.add(steve.player());
		Command give = platform.command("give");
		assertEquals("/give <player> <amount>", give.getUsage());
		give.execute(steve.sender(), "g", new String[] {"steve", "5"});
		give.execute(steve.sender(), "g", new String[] {"steve", "0"});
		give.execute(steve.sender(), "g", new String[] {"steve"});
		platform.command("say").execute(steve.sender(), "say", new String[0]);
		platform.command("say").execute(steve.sender(), "say", new String[] {"hi", "all"});
		platform.command("any").execute(steve.sender(), "any", new String[] {"a", "b", "c"});
		assertEquals(List.of("Steve+5", "hi all", "3 words"), heard);
		assertEquals(List.of("0 is too low, the lowest is 1. Use /give <player> <amount>.", "Use /give <player> <amount>.",
				"Use /say <what you want>."), steve.messages());
		assertEquals(NamedTextColor.RED, steve.received.getFirst().color());
		assertEquals(List.of(), platform.logged());
	}

	@Test
	void cooldownsMakePlayersWait() throws Throwable {
		start(script -> script.command("kit", (sender, args) -> heard.add(sender.getName())).cooldown(seconds(5)));
		FakeSender steve = FakeSender.player("Steve");
		FakeSender console = FakeSender.console();
		use("kit", steve);
		platform.tick(30);
		use("kit", steve);
		use("kit", FakeSender.player("Alex"));
		use("kit", console);
		use("kit", console);
		assertEquals(List.of("Steve", "Alex", "CONSOLE", "CONSOLE"), heard);
		assertEquals(List.of("You can use /kit again in 4 seconds."), steve.messages());
		platform.tick(70);
		use("kit", steve);
		assertEquals("Steve", heard.getLast());
		assertEquals(1, steve.messages().size());
	}

	@Test
	void aCooldownOnlyCountsWhenTheCommandWorked() throws Throwable {
		start(script -> script.command("roll <number>", (sender, args) -> heard.add("" + 6 / Integer.parseInt(args[0])))
				.permission("my.roll").cooldown(seconds(5)));
		FakeSender steve = FakeSender.player("Steve", "my.roll");
		use("roll", FakeSender.player("Alex"), "1");
		use("roll", steve, "x");
		use("roll", steve, "0");
		use("roll", steve, "2");
		use("roll", steve, "3");
		assertEquals(List.of("3"), heard);
		assertEquals(List.of("x isn't a whole number. Use /roll <number>.", "Something went wrong with /roll.",
				"You can use /roll again in 5 seconds."), steve.messages());
	}

	@Test
	void aCooldownIsStillThereAfterAReload() throws Throwable {
		Consumer<TestScript> daily = script -> script.playerCommand("daily", (player, args) -> heard.add("x")).cooldown(seconds(60));
		FakeSender steve = FakeSender.player("Steve");
		start(daily);
		use("daily", steve);
		runtime.close();

		TestScript.onLoad = daily;
		runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader())).start(TestScript.class);
		use("daily", steve);
		assertEquals(List.of("You can use /daily again in 1 minute."), steve.messages());
		assertEquals(1, heard.size());
	}

	@Test
	void cooldownsCanBeReset() throws Throwable {
		start(script -> {
			script.playerCommand("Try", (player, args) -> {
				heard.add("tried");
				if (args.length > 0) Script.resetCooldown("Try", player);
			}).cooldown(seconds(5));
			script.playerCommand("again", (player, args) -> Script.resetCooldown("/try", player));
		});
		FakeSender steve = FakeSender.player("Steve");
		use("try", steve, "it didn't work");
		use("try", steve);
		use("try", steve);
		assertEquals(2, heard.size());
		use("again", steve);
		use("try", steve);
		assertEquals(3, heard.size());
	}

	@Test
	void oldCooldownsAreCleanedUp() throws Throwable {
		Script.vars.set("cooldowns.clean.a", platform.currentMillis() - 1);
		Script.vars.set("cooldowns.clean.b", platform.currentMillis() + 1);
		Script.vars.set("cooldowns.clean.c", "something else");
		start(script -> script.command("clean", (sender, args) -> {}).cooldown(1));
		assertEquals(List.of("b"), Script.vars.keys("cooldowns.clean"));
	}

	private void use(String command, FakeSender who, String... args) {
		platform.command(command).execute(who.sender(), command, args);
	}

	@Test
	void lateCommandsRegisterNextTick() throws Throwable {
		TestScript script = start(it -> {});
		ScriptCommand command = script.command("late", (sender, args) -> {});
		command.description("still counts");
		assertNull(platform.command("late"));
		platform.tick(1);
		assertEquals("still counts", platform.command("late").getDescription());
		assertEquals(1, platform.refreshes);

		script.command("toolate", (sender, args) -> {});
		runtime.close();
		platform.tick(1);
		assertEquals(List.of(), platform.commands);
	}

	@Test
	void playerCommandsRefuseTheConsole() throws Throwable {
		start(script -> script.playerCommand("fly", (player, args) -> heard.add(player.getName())));
		FakeSender console = FakeSender.console();
		platform.command("fly").execute(console.sender(), "fly", new String[0]);
		assertEquals(List.of("Only players can use /fly."), console.messages());
		assertEquals(NamedTextColor.RED, console.received.getFirst().color());
		platform.command("fly").execute(FakeSender.player("Steve").sender(), "fly", new String[0]);
		assertEquals(List.of("Steve"), heard);
	}

	@Test
	void permissionIsChecked() throws Throwable {
		start(script -> script.command("heal", (sender, args) -> heard.add(sender.getName())).permission("my.heal")
				.tabComplete((sender, args) -> List.of("secret")));
		Command heal = platform.command("heal");
		FakeSender steve = FakeSender.player("Steve");
		heal.execute(steve.sender(), "heal", new String[0]);
		assertEquals(List.of("You don't have permission to use /heal."), steve.messages());
		assertEquals(List.of(), heal.tabComplete(steve.sender(), "heal", new String[] {""}));
		heal.execute(FakeSender.player("Alex", "my.heal").sender(), "heal", new String[0]);
		assertEquals(List.of("Alex"), heard);
	}

	@Test
	void tabCompletionFollowsWhatWasTyped() throws Throwable {
		start(script -> {
			script.command("give", (sender, args) -> {})
					.tabComplete((sender, args) -> args.length == 1 ? List.of("Stone", "stick", "Dirt") : null);
			script.command("broken", (sender, args) -> {}).tabComplete((sender, args) -> List.of(args[5]));
		});
		FakeSender steve = FakeSender.player("Steve");
		Command give = platform.command("give");
		assertEquals(List.of("Stone", "stick"), give.tabComplete(steve.sender(), "give", new String[] {"ST"}));
		assertEquals(List.of(), give.tabComplete(steve.sender(), "give", new String[] {"stone", ""}));
		assertEquals(List.of(), platform.command("broken").tabComplete(steve.sender(), "broken", new String[] {""}));
		assertTrue(platform.adminMessages.getFirst().startsWith("Error in Test.java (tab completion of /broken): ArrayIndexOutOfBounds"),
				platform.adminMessages.toString());
	}

	@Test
	void argumentsAreSuggestedByTheirType() throws Throwable {
		start(script -> {
			script.command("mode <on|off|other> <name> <player>", (sender, args) -> {})
					.tabComplete((sender, args) -> args.length == 2 ? List.of("one", "two") : List.of("never"));
			script.command("plain <name>", (sender, args) -> {});
		});
		FakeSender steve = FakeSender.player("Steve");
		platform.online.addAll(List.of(steve.player(), FakeSender.player("Alex").player()));
		Command mode = platform.command("mode");
		assertEquals(List.of("on", "off", "other"), mode.tabComplete(steve.sender(), "mode", new String[] {"O"}));
		assertEquals(List.of("two"), mode.tabComplete(steve.sender(), "mode", new String[] {"on", "t"}));
		assertEquals(List.of("Alex"), mode.tabComplete(steve.sender(), "mode", new String[] {"on", "x", "a"}));
		assertEquals(List.of(), mode.tabComplete(steve.sender(), "mode", new String[] {"on", "x", "Alex", ""}));
		assertEquals(List.of(), platform.command("plain").tabComplete(steve.sender(), "plain", new String[] {""}));
	}

	@Test
	void handlerErrorsNameTheScriptLine() throws Throwable {
		ScriptClassLoader loader = compile("Test", """
				public class Test extends Script {
					@Override
					public void load() {
						command("fail", (sender, args) -> {
							Integer.parseInt(args[0]);
							log("got " + args[0]);
						});
						on(TestEvent.class, event -> {
							throw new java.io.IOException(event.text());
						});
					}
				}
				""");
		ScriptRuntime compiled = runtime(loader);
		compiled.start(loader.loadClass("Test").asSubclass(Script.class));
		Command fail = platform.command("fail");
		fail.execute(FakeSender.console().sender(), "fail", new String[] {"x"});
		fail.execute(FakeSender.console().sender(), "fail", new String[] {"5"});
		platform.fire(new TestEvent("no disk"));
		assertEquals(List.of("Error in Test.java line 5 (/fail): NumberFormatException: For input string: \"x\"",
				"[Test] got 5", "Error in Test.java line 9 (TestEvent): IOException: no disk"), platform.logged());
	}

	@Test
	void aFailingCommandTellsWhoUsedIt() throws Throwable {
		start(script -> script.command("pay", (sender, args) -> Integer.parseInt(args[0])));
		FakeSender steve = FakeSender.player("Steve");
		Command pay = platform.command("pay");
		pay.execute(steve.sender(), "pay", new String[] {"5"});
		assertEquals(List.of(), steve.messages());
		// The second time the error itself is hidden, because it just showed.
		pay.execute(steve.sender(), "pay", new String[] {"x"});
		pay.execute(steve.sender(), "pay", new String[] {"x"});
		assertEquals(List.of("Something went wrong with /pay.", "Something went wrong with /pay."), steve.messages());
		assertEquals(NamedTextColor.RED, steve.received.getFirst().color());
		assertEquals(1, platform.adminMessages.size());
	}

	@Test
	void timersAreCancelledOnUnload() throws Throwable {
		start(script -> {
			script.later(5, () -> heard.add("later"));
			script.every(2, () -> heard.add("every"));
		});
		platform.tick(4);
		assertEquals(List.of("every", "every"), heard);
		runtime.close();
		platform.tick(10);
		assertEquals(2, heard.size());
		assertEquals(List.of(), platform.tasks);
	}

	@Test
	void everyWaitsOnePeriodFirst() throws Throwable {
		start(script -> script.every(3, () -> heard.add("x")));
		platform.tick(2);
		assertEquals(0, heard.size());
		platform.tick(1);
		assertEquals(1, heard.size());
		platform.tick(3);
		assertEquals(2, heard.size());
	}

	@Test
	void timersNeedAtLeastOneTick() throws Throwable {
		start(script -> {
			script.every(0, () -> heard.add("x"));
			script.later(-5, () -> heard.add("y"));
		});
		assertEquals(1, platform.tasks.get(0).period);
		assertEquals(0, platform.tasks.get(1).delay);
	}

	@Test
	void aTimerCanStopItself() throws Throwable {
		start(script -> script.every(1, timer -> {
			heard.add("x");
			if (heard.size() == 3) timer.cancel();
		}));
		platform.tick(10);
		assertEquals(3, heard.size());
	}

	@Test
	void repeatRunsThatManyTimesWithPausesInBetween() throws Throwable {
		List<Task> tasks = new ArrayList<>();
		start(script -> {
			tasks.add(script.repeat(3, 2, i -> heard.add("run " + i)));
			heard.add("after it");
		});
		assertEquals(List.of("after it"), heard);
		platform.tick(1);
		assertEquals(List.of("after it", "run 0"), heard);
		platform.tick(3);
		assertEquals(List.of("after it", "run 0", "run 1"), heard);
		assertFalse(tasks.getFirst().isCancelled());
		platform.tick(1);
		assertEquals(List.of("after it", "run 0", "run 1", "run 2"), heard);
		assertTrue(tasks.getFirst().isCancelled());
		platform.tick(10);
		assertEquals(4, heard.size());
		assertEquals(List.of(), platform.tasks);
	}

	@Test
	void repeatCanStopEarly() throws Throwable {
		start(script -> script.repeat(5, 1, (i, timer) -> {
			heard.add("run " + i);
			if (i == 1) timer.cancel();
		}));
		platform.tick(10);
		assertEquals(List.of("run 0", "run 1"), heard);
	}

	@Test
	void repeatGoesOnAfterAnError() throws Throwable {
		start(script -> script.repeat(2, 1, i -> {
			heard.add("run " + i);
			throw new IllegalStateException("no");
		}));
		platform.tick(10);
		assertEquals(List.of("run 0", "run 1"), heard);
		assertTrue(platform.logged().getFirst().startsWith("Error in Test.java (repeat): IllegalStateException: no"), platform.logged().toString());
	}

	@Test
	void repeatingZeroTimesDoesNothing() throws Throwable {
		start(script -> {
			for (int times : List.of(0, -3)) assertTrue(script.repeat(times, 1, i -> heard.add("run " + i)).isCancelled());
		});
		platform.tick(5);
		assertEquals(List.of(), heard);
		assertEquals(List.of(), platform.tasks);
	}

	@Test
	void tasksCanBeCancelled() throws Throwable {
		List<Task> tasks = new ArrayList<>();
		start(script -> tasks.add(script.later(1, () -> heard.add("x"))));
		assertFalse(tasks.getFirst().isCancelled());
		tasks.getFirst().cancel();
		assertTrue(tasks.getFirst().isCancelled());
		platform.tick(2);
		assertEquals(List.of(), heard);
	}

	@Test
	void finishedTasksAreForgotten() throws Throwable {
		start(script -> script.later(1, () -> heard.add("x")));
		FakePlatform.FakeTask task = platform.tasks.getFirst();
		platform.tick(1);
		assertEquals(List.of("x"), heard);
		runtime.close();
		assertFalse(task.isCancelled(), "it was already done, so nothing should still know it");
	}

	@Test
	void asyncWorkCanComeBackUntilTheScriptUnloads() throws Throwable {
		platform.deferAsync = true;
		TestScript script = start(it -> it.async(() -> it.sync(() -> heard.add("back"))));
		platform.finishAsync();
		platform.tick(1);
		assertEquals(List.of("back"), heard);

		// Async work that's halfway when the script unloads can still call these.
		runtime.close();
		Task late = script.later(1, () -> heard.add("late"));
		script.on(TestEvent.class, event -> heard.add("late"));
		script.command("late", (sender, args) -> {});
		assertTrue(late.isCancelled());
		assertEquals(List.of(), platform.tasks);
		assertEquals(List.of(), platform.listeners);
	}

	@Test
	void aRefusedTaskDoesntStopTheCleanup() throws Throwable {
		TestScript script = start(it -> it.on(TestEvent.class, event -> {}));
		platform.refuseTasks = true;
		assertThrows(IllegalStateException.class, () -> script.later(1, () -> {}));
		runtime.close();
		assertEquals(List.of(), platform.listeners);
	}

	@Test
	void durations() {
		assertEquals(7, Script.ticks(7));
		assertEquals(20, Script.seconds(1));
		assertEquals(10, Script.seconds(0.5));
		assertEquals(1200, Script.minutes(1));
		assertEquals(72000, Script.hours(1));
	}

	@Test
	void messagesUseMiniMessage() throws Throwable {
		FakeSender steve = FakeSender.player("Steve");
		start(script -> {
			script.send(steve.sender(), "<red>hi");
			script.send(steve.sender(), "said: " + script.escape("<red>hi"));
			assertEquals(Component.text("hi", NamedTextColor.RED), script.text("<red>hi"));
			script.log(5);
			assertEquals("Test", script.name());
		});
		assertEquals(NamedTextColor.RED, steve.received.getFirst().color());
		assertEquals(List.of("hi", "said: <red>hi"), steve.messages());
		assertEquals(List.of("[Test] 5"), platform.logged());
	}

	@Test
	void unloadErrorsStillCleanUp() throws Throwable {
		start(script -> script.on(TestEvent.class, event -> {}));
		TestScript.onUnload = () -> {
			assertEquals(1, platform.listeners.size());
			throw new IllegalStateException("x");
		};
		runtime.close();
		runtime.close();
		assertEquals(List.of(), platform.listeners);
		assertEquals(List.of("Error in Test.java (unload): IllegalStateException: x"), platform.logged());
	}

	@Test
	void failedLoadLeavesNothingBehind() {
		RuntimeException error = new RuntimeException("x");
		assertSame(error, assertThrows(RuntimeException.class, () -> start(script -> {
			script.on(TestEvent.class, event -> {});
			script.every(1, () -> {});
			script.command("a", (sender, args) -> {});
			TestScript.onUnload = () -> heard.add("unload");
			throw error;
		})));
		platform.tick(2);
		assertEquals(List.of(), platform.listeners);
		assertEquals(List.of(), platform.tasks);
		assertEquals(List.of(), platform.commands);
		assertEquals(List.of(), heard);
	}

	static class BrokenField extends Script {
		{
			on(TestEvent.class, event -> {});
		}

		final int number = Integer.parseInt("x");

		@Override
		public void load() {}
	}

	static class NeedsSomething extends Script {
		NeedsSomething(String something) {}

		@Override
		public void load() {}
	}

	@Test
	void constructorErrorsAreLoadErrors() {
		assertThrows(NumberFormatException.class, () -> runtime.start(BrokenField.class));
		assertEquals(List.of(), platform.listeners);
	}

	@Test
	void scriptsNeedAConstructorWithoutParameters() {
		assertEquals("NeedsSomething needs a constructor without parameters.",
				assertThrows(IllegalStateException.class, () -> runtime.start(NeedsSomething.class)).getMessage());
	}

	@Test
	void otherClassesCanUseWhatAScriptHas() throws Throwable {
		ScriptClassLoader loader = compile("Test", """
				public class Test extends Script {
					@Override
					public void load() { new Round(this).start(); }
				}

				class Round {
					private final Script script;

					Round(Script script) { this.script = script; }

					void start() {
						vars.set("-round", 1);
						script.later(seconds(1), () -> script.log("round " + vars.getInt("-round")));
						script.on(TestEvent.class, event -> script.log(escape("<red>") + event.text()));
					}
				}
				""");
		runtime(loader).start(loader.loadClass("Test").asSubclass(Script.class));
		platform.tick(20);
		platform.fire(new TestEvent("event"));
		assertEquals(List.of("[Test] round 1", "[Test] \\<red>event"), platform.logged());
	}

	@Test
	void autoImportsCoverTheScriptApi() {
		assertNotNull(compile("Everything", """
				public class Everything extends Script {
					private final Map<UUID, ItemStack> kits = new HashMap<>();
					private Task timer;

					@Override
					public void load() {
						on(PlayerJoinEvent.class, event -> event.getPlayer().getInventory().addItem(new ItemStack(Material.BREAD)));
						on(BlockBreakEvent.class, EventPriority.HIGH, event -> event.setCancelled(event.getBlock().getType() == Material.BEDROCK));
						playerCommand("up", (player, args) -> player.setVelocity(new Vector(0, 1, 0)))
								.permission("my.up").aliases("fly").tabComplete((sender, args) -> List.of("high"));
						timer = every(minutes(5), this::remind);
						every(seconds(1), task -> { if (players().isEmpty()) task.cancel(); });
						async(() -> {
							String text = java.nio.file.Files.readString(java.nio.file.Path.of("x"));
							sync(() -> broadcast(text));
						});
						long coins = vars.add("coins." + name(), 5);
						List<String> names = vars.getList("names");
						Location spawn = world("world").getSpawnLocation();
						Player steve = player("Steve");
						steve.sendMessage(Component.text("hi"));
						console("say " + coins + names + spawn + plugin().getName());
					}

					private void remind() {
						for (Player player : players()) send(player, "<gold>Vote!");
					}
				}
				"""));
	}

	private TestScript start(Consumer<TestScript> onLoad) throws Throwable {
		TestScript.onLoad = onLoad;
		TestScript.onUnload = () -> {};
		return (TestScript) runtime.start(TestScript.class);
	}

	private ScriptRuntime runtime(ScriptClassLoader loader) {
		return new ScriptRuntime("Test", platform, reporter, loader);
	}

	private static ScriptClassLoader compile(String name, String text) {
		CompileResult result = COMPILER.compile(ScriptSource.of(name, text));
		assertTrue(result.ok(), result.errors().toString());
		return new ScriptClassLoader(result.classes(), ScriptRuntimeTest.class.getClassLoader());
	}
}
