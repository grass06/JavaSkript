package dev.scriptjava;

import net.kyori.adventure.text.Component;
import org.bukkit.inventory.ItemStack;

/** A map that shows a part of a picture. */
interface PictureMap {
	/** Its number. The server saves it, so the same one can be used again after a restart. */
	int id();

	/** @param pixels the numbers of their colors, row by row */
	void show(byte[] pixels);

	/** @param name may be null */
	ItemStack item(Component name);

	/** From now on it's empty. */
	void stop();
}
