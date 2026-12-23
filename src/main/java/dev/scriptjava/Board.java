package dev.scriptjava;

import net.kyori.adventure.text.Component;

/** What one player has on the right side of their screen. */
interface Board {
	void title(Component title);

	/**
	 * @param line 0 is at the top
	 * @param text null takes the line away
	 */
	void line(int line, Component text);

	/** Makes the player see it, unless something newer is in its place. */
	void show();

	/** Gives the place back to what was there before. */
	void remove();
}
