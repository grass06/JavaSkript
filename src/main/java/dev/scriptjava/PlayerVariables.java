package dev.scriptjava;

import java.util.UUID;
import java.util.function.BiFunction;

/**
 * The variables of one player: {@code vars.of(player).add("coins", 5)}. The player doesn't have to be online.
 *
 * <p>They're between the other ones, with the player's id behind the first part of the name. So {@code
 * vars.of(player).get("coins")} is the same as {@code vars.get("coins." + player.getUniqueId())}, and {@code
 * vars.delete("coins")} takes everyone's coins away.
 */
public final class PlayerVariables extends AnyVariables {
	private final Variables all;
	private final UUID player;

	PlayerVariables(Variables all, UUID player) {
		this.all = all;
		this.player = player;
	}

	/** A player's "notes.shopping" is called "notes.(id).shopping". */
	static String fullName(String name, UUID player) {
		Variables.check(name);
		String first = Variables.firstPart(name);
		return first + "." + player + name.substring(first.length());
	}

	@Override
	<T> T with(String name, BiFunction<Variables, String, T> code) {
		return code.apply(all, fullName(name, player));
	}
}
