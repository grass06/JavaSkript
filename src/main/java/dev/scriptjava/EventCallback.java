package dev.scriptjava;

import org.bukkit.event.Event;

/** Code that runs when an event happens. */
@FunctionalInterface
public interface EventCallback<E extends Event> {
	void run(E event) throws Exception;
}
