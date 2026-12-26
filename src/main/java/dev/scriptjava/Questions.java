package dev.scriptjava;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;

/** What players still have to answer in the chat. A new question takes the place of the old one, also between scripts. */
final class Questions {
	/** After this many ticks, what someone writes isn't the answer any more. */
	static final long TICKS = 60 * 20;

	private record Question(ScriptRuntime script, long end, TextCallback code) {}

	private static final Map<UUID, Question> OPEN = new ConcurrentHashMap<>();

	private Questions() {}

	static void add(Player player, ScriptRuntime script, long now, TextCallback code) {
		OPEN.put(player.getUniqueId(), new Question(script, now + TICKS * 50, code));
	}

	/** Gives what to do with the answer, and forgets the question. Null when this script didn't ask anything. */
	static TextCallback take(Player player, ScriptRuntime script, long now) {
		Question question = OPEN.get(player.getUniqueId());
		if (question == null || question.script != script || !OPEN.remove(player.getUniqueId(), question)) return null;
		return now < question.end ? question.code : null;
	}

	static void remove(Player player) {
		OPEN.remove(player.getUniqueId());
	}

	static void removeAll(ScriptRuntime script) {
		OPEN.values().removeIf(question -> question.script == script);
	}
}
