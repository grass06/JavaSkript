package dev.scriptjava;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** What the code of /script run gets put in: a script that also knows who typed it. */
public abstract class TypedCode extends Script {
	/** What {@link #run} returns when the code itself doesn't return something. */
	protected static final Object NOTHING = new Object();

	protected CommandSender sender;
	/** The sender, or null when that's the console. */
	protected Player player;

	/** The code isn't in here, because it has to wait until the sender is known. */
	@Override
	public void load() {}

	protected abstract Object run() throws Throwable;
}
