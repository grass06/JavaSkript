package dev.scriptjava;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.scriptjava.internal.ScriptClassLoader;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.kyori.adventure.text.Component;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Questions in the chat, and forms. */
class AskTest extends RunningScriptTest {
	private final FakeSender steve = FakeSender.player("Steve");
	private final FakeSender alex = FakeSender.player("Alex");

	@AfterEach
	void close() {
		runtime.close();
	}

	private boolean isRead(FakeSender who, String text) {
		Component message = Component.text(text);
		AsyncChatEvent event = new AsyncChatEvent(true, who.player(), Set.of(), null, message, message, null);
		platform.fire(event);
		return !event.isCancelled();
	}

	@Test
	void theNextMessageIsTheAnswer() throws Throwable {
		TestScript script = start(it -> it.ask(steve.player(), "<yellow>Your pet's name?", answer -> heard.add("pet " + answer)));
		assertEquals(List.of("Your pet's name?"), steve.messages());
		assertTrue(isRead(alex, "hello"));
		assertFalse(isRead(steve, "<red>Rex"));
		// It has to wait for the main thread.
		assertEquals(List.of(), heard);
		platform.tick(1);
		assertEquals(List.of("pet <red>Rex"), heard);
		assertTrue(isRead(steve, "hello"));
		platform.tick(1);
		assertEquals(1, heard.size());

		script.ask(steve.player(), "First?", first -> script.ask(steve.player(), "Second?", second -> heard.add(first + second)));
		isRead(steve, "a");
		platform.tick(1);
		assertFalse(isRead(steve, "b"));
		platform.tick(1);
		assertEquals("ab", heard.getLast());
	}

	@Test
	void questionsRunOut() throws Throwable {
		TestScript script = start(it -> it.ask(steve.player(), "Name?", answer -> heard.add(answer)));
		platform.tick(59 * 20);
		assertFalse(isRead(steve, "in time"));
		script.ask(steve.player(), "Name?", answer -> heard.add(answer));
		platform.tick(60 * 20);
		assertTrue(isRead(steve, "too late"));
		script.ask(steve.player(), "Name?", answer -> heard.add(answer));
		platform.fire(new PlayerQuitEvent(steve.player(), Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
		assertTrue(isRead(steve, "back again"));
		script.ask(steve.player(), "Name?", answer -> heard.add(answer));
		runtime.close();
		assertTrue(isRead(steve, "gone"));
		platform.tick(1);
		assertEquals(List.of("in time"), heard);
	}

	@Test
	void theNewestQuestionCounts() throws Throwable {
		start(it -> it.ask(steve.player(), "A?", answer -> heard.add("a " + answer)));
		ScriptRuntime other = runtime(new ScriptClassLoader(Map.of(), getClass().getClassLoader()));
		start(other, it -> it.ask(steve.player(), "B?", answer -> heard.add("b " + answer)));
		assertFalse(isRead(steve, "yes"));
		assertTrue(isRead(steve, "hello"));
		platform.tick(1);
		assertEquals(List.of("b yes"), heard);
		other.close();
	}

	/** What a player's game sends. */
	static DialogResponseView sent(Map<String, ?> values) {
		return (DialogResponseView) Proxy.newProxyInstance(AskTest.class.getClassLoader(), new Class<?>[] {DialogResponseView.class},
				(_, method, args) -> method.getReturnType().isInstance(values.get(args[0])) ? values.get(args[0]) : null);
	}

	private Form everything(TestScript script) {
		return script.form("<gold>Report").line("Tell us").text("who", "Who?").longText("why", "Why?").checkbox("again", "Not the first time")
				.choice("kind", "What?", "<red>Cheating", "Spam").slider("times", "How often?", 1, 10, 3)
				.button("Send", (player, answers) -> heard.add(player.getName() + ": " + answers))
				.button("Cancel", player -> heard.add("cancelled"));
	}

	@Test
	void formsGiveTheAnswers() throws Throwable {
		start(script -> everything(script).open(steve.player()));
		Form form = platform.forms.get(steve.player());
		assertEquals(List.of("Tell us"), form.lines);
		form.clicked(steve.player(), form.buttons.getFirst(),
				sent(Map.of("who", "Al\nex", "why", "bad\nvery bad", "again", true, "kind", "Spam", "times", 7f)));
		assertEquals(List.of(), heard);
		platform.tick(1);
		assertEquals(List.of("Steve: who=Al ex why=bad\nvery bad again=true kind=Spam times=7"), heard);
		form.clicked(steve.player(), form.buttons.getLast(), sent(Map.of()));
		platform.tick(1);
		assertEquals("cancelled", heard.getLast());
	}

	@Test
	void whatAGameSendsIsChecked() throws Throwable {
		start(script -> everything(script).open(steve.player()));
		Form form = platform.forms.get(steve.player());
		form.clicked(steve.player(), form.buttons.getFirst(), sent(Map.of("who", "x".repeat(5000), "kind", "Everything", "times", 1000f)));
		form.clicked(steve.player(), form.buttons.getFirst(), sent(Map.of("times", Float.NaN)));
		form.clicked(steve.player(), form.buttons.getFirst(), sent(Map.of()));
		platform.tick(1);
		assertEquals(List.of("Steve: who=" + "x".repeat(256) + " why= again=false kind=Cheating times=10",
				"Steve: who= why= again=false kind=Cheating times=1", "Steve: who= why= again=false kind=Cheating times=3"), heard);
	}

	@Test
	void formsCloseWithTheScript() throws Throwable {
		TestScript script = start(it -> {
			everything(it).open(steve.player());
			it.confirm(alex.player(), "Sure?", player -> heard.add("yes from " + player.getName()));
		});
		Form sure = platform.forms.get(alex.player());
		assertEquals(List.of("<green><lang:gui.yes>", "<red><lang:gui.no>"), sure.buttons.stream().map(Form.Button::text).toList());
		sure.clicked(alex.player(), sure.buttons.getLast(), sent(Map.of()));
		sure.clicked(alex.player(), sure.buttons.getFirst(), sent(Map.of()));
		platform.tick(1);
		assertEquals(List.of("yes from Alex"), heard);
		runtime.close();
		// Alex pressed a button, so that one is closed already.
		assertEquals(Set.of(alex.player()), platform.forms.keySet());
		everything(script).open(steve.player());
		sure.clicked(alex.player(), sure.buttons.getFirst(), sent(Map.of()));
		platform.tick(1);
		assertEquals(1, heard.size());
		assertEquals(1, platform.forms.size());
	}

	@Test
	void mistakesAreExplained() throws Throwable {
		start(script -> {
			Form form = script.form("x").text("who", "Who?").checkbox("on", "On?");
			assertMistake("'my name' can't be a name here. Use letters, numbers and _, like \"amount\".", () -> form.text("my name", ""));
			assertMistake("There are two called \"who\" in this form.", () -> form.slider("who", "", 1, 2));
			assertMistake("\"kind\" needs at least one option.", () -> form.choice("kind", ""));
			assertMistake("Two options of \"kind\" are the same.", () -> form.choice("kind", "", "<red>a", "<blue>a"));
			assertMistake("The highest number of \"n\" has to be more than the lowest.", () -> form.slider("n", "", 5, 5));
			assertEquals("This form has no button. Add one with .button(\"Send\", (player, answers) -> ...).",
					assertThrows(IllegalStateException.class, () -> form.open(steve.player())).getMessage());
			Answers answers = new Answers(Map.of("who", "Alex"));
			assertEquals("Alex", answers.text("who"));
			assertMistake("There's nothing called \"why\" in this form, only \"who\".", () -> answers.text("why"));
			assertMistake("\"who\" isn't for answers.number. Use answers.text(\"who\").", () -> answers.number("who"));
			assertMistake("There's nothing called \"why\" in this form.", () -> new Answers(Map.of()).checked("why"));
		});
	}

	private static void assertMistake(String message, Runnable wrong) {
		assertEquals(message, assertThrows(IllegalArgumentException.class, wrong::run).getMessage());
	}
}
