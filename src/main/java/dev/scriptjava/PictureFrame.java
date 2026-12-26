package dev.scriptjava;

import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.GlowItemFrame;
import org.bukkit.entity.ItemFrame;

/** One map of a picture that hangs somewhere. */
final class PictureFrame extends ScriptEntity<PictureFrame> {
	final Picture picture;
	/** Which one of its maps, from 0. */
	final int number;
	private final BlockFace side;
	private final PictureMap map;
	private final boolean glowing;

	/** @param place the corner of its block with the lowest numbers */
	PictureFrame(ScriptRuntime script, Location place, BlockFace side, Picture picture, int number, PictureMap map, boolean glowing) {
		super(script, place, glowing ? GlowItemFrame.class : ItemFrame.class, null);
		this.side = side;
		this.picture = picture;
		this.number = number;
		this.map = map;
		this.glowing = glowing;
	}

	/** Whether they would be inside of each other. */
	boolean isAtPlaceOf(PictureFrame other) {
		return side == other.side && place().equals(other.place());
	}

	boolean looksLike(PictureFrame other) {
		return map == other.map && glowing == other.glowing;
	}

	@Override
	void prepare(Entity entity) {
		ItemFrame frame = (ItemFrame) entity;
		frame.setFacingDirection(side, true);
		// It doesn't need a wall then, and nobody can turn the map.
		frame.setFixed(true);
		frame.setVisible(false);
		frame.setInvulnerable(true);
	}

	@Override
	void dress(Entity entity) {
		// Without a name, because those float in front of it.
		((ItemFrame) entity).setItem(map.item(null), false);
	}

	@Override
	PictureFrame self() {
		return this;
	}
}
