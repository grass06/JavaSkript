package dev.scriptjava;

import java.util.List;
import java.util.UUID;

/**
 * The variables of one player: {@code vars.of(player).add("coins", 5)}. The player doesn't have to be online.
 *
 * <p>They're between the other ones, with the player's id behind the first part of the name. So {@code
 * vars.of(player).get("coins")} is the same as {@code vars.get("coins." + player.getUniqueId())}, and {@code
 * vars.delete("coins")} takes everyone's coins away.
 */
public final class PlayerVariables extends AbstractVariables {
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

	private String fullName(String name) {
		return fullName(name, player);
	}

	@Override
	public void set(String name, Object value) {
		all.set(fullName(name), value);
	}

	@Override
	public void delete(String name) {
		all.delete(fullName(name));
	}

	@Override
	public boolean has(String name) {
		return all.has(fullName(name));
	}

	@Override
	public List<String> keys(String name) {
		return all.keys(fullName(name));
	}

	@Override
	public Object get(String name) {
		return all.get(fullName(name));
	}

	@Override
	public <T> T get(String name, Class<T> type) {
		return all.get(fullName(name), type);
	}

	@Override
	public String getString(String name, String fallback) {
		return all.getString(fullName(name), fallback);
	}

	@Override
	public long add(String name, long amount) {
		return all.add(fullName(name), amount);
	}

	@Override
	public double add(String name, double amount) {
		return all.add(fullName(name), amount);
	}
}
