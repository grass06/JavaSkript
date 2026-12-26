package dev.scriptjava;

import java.util.function.Consumer;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Transformation;
import org.joml.Vector3f;

/**
 * Something in the world that belongs to a script. The server doesn't save it, so there are never two of them. When it's gone,
 * because nobody was around or because of /kill, it comes back.
 *
 * @param <S> the class itself, for methods that can be chained
 */
abstract class ScriptEntity<S extends ScriptEntity<S>> {
	final ScriptRuntime script;
	private final Class<? extends Entity> type;
	/** The script's own changes to a new one, or null. */
	private final Consumer<Entity> look;
	private Location place;
	private double size = 1;
	/** The last one. Null when there wasn't one yet. */
	private Entity entity;
	private boolean removed;

	ScriptEntity(ScriptRuntime script, Location place, Class<? extends Entity> type, Consumer<Entity> look) {
		if (place == null || place.getWorld() == null) throw new IllegalArgumentException("This place has no world. Is the world's name right?");
		this.script = script;
		this.place = place.clone();
		this.type = type;
		this.look = look;
	}

	/** Changes a new one before anyone sees it. */
	abstract void prepare(Entity entity);

	/** Makes it look the way it should be now. */
	abstract void dress(Entity entity);

	abstract S self();

	Location place() {
		return place;
	}

	/** Takes care that it's there, if that part of the world is loaded. */
	void keep() {
		if (removed || entity() != null || !script.platform().isLoaded(place)) return;
		entity = spawn(type);
	}

	private <E extends Entity> E spawn(Class<E> type) {
		Consumer<Entity> prepare = made -> {
			made.setPersistent(false);
			prepare(made);
			dress(made);
			if (size != 1) resize(made);
			if (look != null) look.accept(made);
		};
		return script.platform().spawn(place, type, prepare);
	}

	/** After something about it changed. */
	S update() {
		if (entity() != null) dress(entity);
		return self();
	}

	/** Makes it bigger or smaller. 1 is normal, and 2 is twice as big. */
	public S size(double size) {
		this.size = size;
		if (entity() != null) resize(entity);
		return self();
	}

	private void resize(Entity entity) {
		if (entity instanceof LivingEntity living) {
			living.getAttribute(Attribute.SCALE).setBaseValue(size);
		} else if (entity instanceof Display display) {
			Transformation now = display.getTransformation();
			display.setTransformation(new Transformation(now.getTranslation(), now.getLeftRotation(), new Vector3f((float) size), now.getRightRotation()));
		}
	}

	/** Takes it out of the world. */
	void hide() {
		if (entity != null) entity.remove();
		entity = null;
	}

	/** The one that's in the world now, to change more about it. Null while that part of the world isn't loaded. */
	public Entity entity() {
		return entity != null && entity.isValid() ? entity : null;
	}

	/** Puts it somewhere else. */
	public S move(Location place) {
		if (place.getWorld() == null) throw new IllegalArgumentException("This place has no world.");
		this.place = place.clone();
		if (entity() != null && script.platform().isLoaded(place)) {
			entity.teleport(this.place);
		} else {
			hide();
			keep();
		}
		return self();
	}

	/** Takes it away for good. */
	public void remove() {
		removed = true;
		hide();
		script.entities().forget(this);
	}
}
