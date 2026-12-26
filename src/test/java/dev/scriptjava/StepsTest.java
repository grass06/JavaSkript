package dev.scriptjava;

import static dev.scriptjava.Script.pause;
import static dev.scriptjava.Script.pauseUntil;
import static dev.scriptjava.Script.seconds;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.kyori.adventure.text.Component;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** A mistake here could make both threads wait for each other. */
@Timeout(20)
class StepsTest extends RunningScriptTest {
	private final FakeSender steve = FakeSender.player("Steve");

	@AfterEach
	void close() {
		runtime.close();
	}

	@Test
	void codeCanWaitInTheMiddle() throws Throwable {
		TestScript script = start(_ -> {});
		Task task = script.steps(() -> {
			assertTrue(platform.isMainThread());
			heard.add("a");
			pause(seconds(1));
			heard.add("b");
			for (int i = 0; i < 2; i++) {
				pause(5);
				heard.add("c" + i);
			}
			pause(0);
			heard.add("d");
		});
		heard.add("next");
		assertEquals(List.of("a", "next"), heard);
		platform.tick(19);
		assertEquals(2, heard.size());
		platform.tick(1);
		assertEquals("b", heard.getLast());
		platform.tick(5);
		assertEquals("c0", heard.getLast());
		platform.tick(5);
		assertEquals("c1", heard.getLast());
		platform.tick(1);
		assertEquals("d", heard.getLast());
		platform.tick(100);
		assertEquals(6, heard.size());
		assertFalse(task.isCancelled());
		assertEquals(List.of(), platform.tasks);
		assertEquals(List.of(), platform.logged());
	}

	@Test
	void theyWaitForSomethingToBeTrue() throws Throwable {
		boolean[] open = {false};
		TestScript script = start(it -> it.steps(() -> {
			pauseUntil(() -> open[0]);
			heard.add("open");
		}));
		platform.tick(100);
		assertEquals(List.of(), heard);
		open[0] = true;
		platform.tick(1);
		assertEquals(List.of("open"), heard);
		script.steps(() -> {
			pauseUntil(() -> true);
			heard.add("at once");
		});
		assertEquals("at once", heard.getLast());
	}

	@Test
	void stoppedCodeCanStillCleanUp() throws Throwable {
		TestScript script = start(_ -> {});
		Task task = script.steps(() -> {
			try {
				while (true) {
					heard.add("on");
					pause(10);
				}
			} catch (Exception e) {
				heard.add("not an exception");
			} finally {
				heard.add("off");
			}
		});
		platform.tick(10);
		task.cancel();
		assertEquals(List.of("on", "on", "off"), heard);
		assertTrue(task.isCancelled());
		task.cancel();
		platform.tick(100);
		assertEquals(3, heard.size());
		assertEquals(List.of(), platform.tasks);

		// From the inside it stops at the next pause.
		Task[] self = {null};
		self[0] = script.steps(() -> {
			pause(1);
			self[0].cancel();
			heard.add("last");
			pause(1);
			heard.add("never");
		});
		platform.tick(5);
		assertEquals("last", heard.getLast());
	}

	@Test
	void theyEndWithTheScript() throws Throwable {
		TestScript script = start(it -> it.steps(() -> {
			try {
				pause(100);
				heard.add("never");
			} finally {
				heard.add("end " + it.later(1, () -> heard.add("too late")).isCancelled());
			}
		}));
		TestScript.onUnload = () -> heard.add("unload");
		runtime.close();
		assertEquals(List.of("unload", "end true"), heard);
		platform.tick(200);
		assertEquals(2, heard.size());
		assertTrue(script.steps(() -> heard.add("closed")).isCancelled());
		assertEquals(2, heard.size());
	}

	/** Like code that disables its own script. */
	@Test
	void theyCanEndTheirOwnScript() throws Throwable {
		start(it -> it.steps(() -> {
			pause(1);
			runtime.close();
			heard.add("closed");
			pause(1);
			heard.add("never");
		}));
		platform.tick(5);
		assertEquals(List.of("closed"), heard);
	}

	@Test
	void anErrorSaysWhere() throws Throwable {
		TestScript script = start(_ -> {});
		script.steps(() -> {
			pause(1);
			throw new IllegalStateException("oops");
		});
		platform.tick(1);
		assertEquals(List.of("Error in Test.java (steps): IllegalStateException: oops"), platform.logged());
		platform.tick(5);
		assertEquals(1, platform.logs.size());
	}

	@Test
	void stepsCanStartOthers() throws Throwable {
		start(script -> script.steps(() -> {
			script.steps(() -> {
				heard.add("inner 1");
				pause(2);
				heard.add("inner 2");
				pause(2);
				heard.add("inner 3");
			});
			heard.add("outer 1");
			pause(3);
			heard.add("outer 2");
		}));
		assertEquals(List.of("inner 1", "outer 1"), heard);
		platform.tick(4);
		assertEquals(List.of("inner 1", "outer 1", "inner 2", "outer 2", "inner 3"), heard);
	}

	@Test
	void onlyStepsCanPause() throws Throwable {
		String help = "pause only works in steps(() -> { ... }). Everywhere else there's later(...).";
		assertEquals(help, assertThrows(IllegalStateException.class, () -> pause(1)).getMessage());
		start(script -> {
			// The server is in the middle of something here, so it can't wait for other code of the script.
			script.on(TestEvent.class, _ -> pause(1));
			script.steps(() -> {
				platform.fire(new TestEvent("x"));
				pause(1);
				heard.add("still works");
			});
			assertEquals("ask without an answer -> only works in steps(() -> { ... }).",
					assertThrows(IllegalStateException.class, () -> script.ask(steve.player(), "Name?")).getMessage());
			assertEquals("confirm without a player -> only works in steps(() -> { ... }).",
					assertThrows(IllegalStateException.class, () -> script.confirm(steve.player(), "Sure?")).getMessage());
		});
		assertEquals(List.of("Error in Test.java (TestEvent): IllegalStateException: " + help), platform.logged());
		platform.tick(1);
		assertEquals(List.of("still works"), heard);
	}

	@Test
	void theyStopWhenThePlayerLeaves() throws Throwable {
		TestScript script = start(it -> it.steps(steve.player(), () -> {
			try {
				while (true) {
					heard.add("on");
					pause(10);
				}
			} finally {
				heard.add("bye " + steve.player().getName());
			}
		}));
		platform.tick(10);
		platform.fire(new PlayerQuitEvent(FakeSender.player("Alex").player(), Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
		assertEquals(List.of("on", "on"), heard);
		platform.fire(new PlayerQuitEvent(steve.player(), Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
		assertEquals(List.of("on", "on", "bye Steve"), heard);
		platform.tick(1);
		assertEquals(List.of(), platform.tasks);
		steve.online = false;
		script.steps(steve.player(), () -> heard.add("gone already"));
		assertEquals(3, heard.size());
	}

	private void write(String text) {
		Component message = Component.text(text);
		platform.fire(new AsyncChatEvent(true, steve.player(), Set.of(), null, message, message, null));
	}

	@Test
	void questionsGiveTheAnswer() throws Throwable {
		TestScript script = start(it -> it.steps(() -> {
			String name = it.ask(steve.player(), "Name?");
			String color = it.ask(steve.player(), "Color?");
			heard.add(name + " " + color);
		}));
		write("Rex");
		platform.tick(1);
		assertEquals(List.of("Name?", "Color?"), steve.messages());
		platform.tick(59 * 20);
		assertEquals(List.of(), heard);
		write("red");
		platform.tick(1);
		assertEquals(List.of("Rex red"), heard);

		// Without an answer the code stops there.
		script.steps(() -> {
			try {
				heard.add(script.ask(steve.player(), "Name?"));
			} finally {
				heard.add("end");
			}
		});
		platform.tick(59 * 20);
		assertEquals(1, heard.size());
		platform.tick(20);
		assertEquals(List.of("Rex red", "end"), heard);
		write("too late");
		platform.tick(1);
		assertEquals(2, heard.size());
		assertEquals(List.of(), platform.tasks);
	}

	@Test
	void sureOrNot() throws Throwable {
		DialogResponseView nothing = AskTest.sent(Map.of());
		TestScript script = start(_ -> {});
		TaskCallback code = () -> heard.add("" + script.confirm(steve.player(), "Sure?"));
		script.steps(code);
		Form form = platform.forms.get(steve.player());
		assertTrue(form.escapePressesLast);
		platform.tick(5000);
		assertEquals(List.of(), heard);
		form.clicked(steve.player(), form.buttons.getFirst(), nothing);
		platform.tick(1);
		script.steps(code);
		form = platform.forms.get(steve.player());
		form.clicked(steve.player(), form.buttons.getLast(), nothing);
		platform.tick(1);
		assertEquals(List.of("true", "false"), heard);

		script.steps(code);
		steve.online = false;
		platform.tick(200);
		assertEquals(List.of(), platform.tasks);
		assertEquals(2, heard.size());
	}

	@Test
	void thereIsAMost() throws Throwable {
		TestScript script = start(_ -> {});
		List<Task> tasks = new ArrayList<>();
		for (int i = 0; i < Steps.MOST; i++) tasks.add(script.steps(() -> pause(10)));
		script.steps(() -> {
			heard.add("before");
			pause(10);
			heard.add("never");
		});
		assertEquals(List.of("Error in Test.java (steps): IllegalStateException: 500 steps are waiting already, and that's the most."
				+ " For something that happens this often, use later(...)."), platform.logged());
		tasks.getFirst().cancel();
		script.steps(() -> {
			pause(5);
			heard.add("room again");
		});
		platform.tick(10);
		assertEquals(List.of("before", "room again"), heard);
	}
}
