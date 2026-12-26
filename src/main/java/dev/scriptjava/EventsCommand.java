package dev.scriptjava;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/** What /script events does: someone does something in the game, and sees which events that were. */
final class EventsCommand {
	static final int SECONDS = 10;
	/** So many lines fit in a hint. */
	private static final int MOST_LINES = 25;

	/** One time that someone wants to know it. */
	private final class Watch implements Listener {
		private final CommandSender sender;
		/** Null for the console. */
		private final Player player;
		private final Map<Class<?>, EventKind> kinds;
		private final Set<EventKind> shown = new HashSet<>();
		/** What isn't about this player, in the order it happened. */
		private final Map<EventKind, Component> others = new LinkedHashMap<>();
		private final Task end;

		Watch(CommandSender sender, List<EventKind> all) {
			this.sender = sender;
			player = sender instanceof Player someone ? someone : null;
			kinds = all.stream().collect(Collectors.toMap(kind -> kind.type, kind -> kind));
			EventKind.withOwnList(all).forEach(this::listen);
			end = platform.runLater(SECONDS * 20, this::finish);
		}

		private <E extends Event> void listen(Class<E> type) {
			platform.listen(this, type, EventPriority.MONITOR, this::happened);
		}

		/** Some of them, like the chat, happen on other threads. */
		private synchronized void happened(Event event) {
			EventKind kind = kindOf(event.getClass());
			if (kind == null || shown.contains(kind)) return;
			if (player != null && kind.isAbout(event, player)) {
				shown.add(kind);
				others.remove(kind);
				sender.sendMessage(line(kind, event));
			} else if (!others.containsKey(kind)) {
				others.put(kind, line(kind, event));
			}
		}

		/** The server has its own classes for some of them. */
		private EventKind kindOf(Class<?> type) {
			return type == null || kinds.containsKey(type) ? kinds.get(type) : kindOf(type.getSuperclass());
		}

		private synchronized void finish() {
			stop();
			if (player == null) send(sender, others.isEmpty() ? "Nothing happened." : "These happened:");
			else send(sender, "That's it." + (others.isEmpty() ? "" : " These happened too, maybe not because of you:"));
			others.values().forEach(sender::sendMessage);
		}

		private void stop() {
			end.cancel();
			platform.stopListening(this);
			watching.remove(sender, this);
		}
	}

	private final Platform platform;
	private final Map<CommandSender, Watch> watching = new HashMap<>();

	EventsCommand(Platform platform) {
		this.platform = platform;
	}

	void run(CommandSender sender) {
		platform.runAsync(() -> {
			List<EventKind> all = EventKind.all();
			platform.runSync(() -> {
				if (watching.containsKey(sender)) watching.get(sender).stop();
				watching.put(sender, new Watch(sender, all));
				send(sender, sender instanceof Player
						? "Do something in the game now. For " + SECONDS + " seconds I'll show what happens. A click copies the code for it."
						: "For " + SECONDS + " seconds I'll look at what happens.");
			});
		});
	}

	private static Component line(EventKind kind, Event event) {
		List<String> about = kind.describe(event);
		Component hint = Component.join(JoinConfiguration.newlines(), about.stream().limit(MOST_LINES).map(EventsCommand::colored).toList());
		return Component.text("  ").append(Component.text(kind.type.getSimpleName(), NamedTextColor.YELLOW)
				.clickEvent(ClickEvent.copyToClipboard(kind.code())).hoverEvent(hint));
	}

	private static Component colored(String line) {
		int code = line.indexOf(" = ");
		if (code < 0) return Component.text(line, NamedTextColor.GRAY);
		return Component.text(line.substring(0, code), NamedTextColor.YELLOW).append(Component.text(line.substring(code), NamedTextColor.WHITE));
	}

	private static void send(CommandSender to, String text) {
		to.sendMessage(Component.text(text, NamedTextColor.GOLD));
	}
}
