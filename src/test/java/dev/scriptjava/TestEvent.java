package dev.scriptjava;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** An event that works without a server. Public, so that test scripts can listen to it. */
public class TestEvent extends Event {
	private static final HandlerList HANDLERS = new HandlerList();

	private final String text;

	public TestEvent(String text) {
		this.text = text;
	}

	public String text() {
		return text;
	}

	@Override
	public HandlerList getHandlers() {
		return HANDLERS;
	}

	public static HandlerList getHandlerList() {
		return HANDLERS;
	}
}
