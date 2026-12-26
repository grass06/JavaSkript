package dev.scriptjava;

import java.util.Comparator;
import java.util.function.Consumer;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;

/**
 * Someone who only stands there, and does something when a player clicks on them: {@code npc(place, "<gold>Bob")
 * .skin("Notch").onClick(player -> ...)}. Nobody can hurt or push them. They go away with the script.
 */
public final class Npc extends ScriptEntity<Npc> {
	/** In blocks. */
	private static final double SEES = 10;

	private final boolean isPlayer;
	private String name;
	private String skin;
	private PlayerCallback click;
	private boolean looksAtPlayers;

	Npc(ScriptRuntime script, Location place, String name, Class<? extends Entity> type, Consumer<Entity> look) {
		super(script, place, type, look);
		isPlayer = type == Mannequin.class;
		this.name = name;
	}

	@Override
	void prepare(Entity entity) {
		entity.setInvulnerable(true);
		entity.setGravity(false);
		entity.setSilent(true);
		if (entity instanceof LivingEntity living) {
			living.setAI(false);
			living.setRemoveWhenFarAway(false);
		}
		if (entity instanceof Mannequin mannequin) {
			mannequin.setImmovable(true);
			// Without this it says "NPC" below the name.
			mannequin.setDescription(null);
		}
	}

	@Override
	void dress(Entity entity) {
		if (!name.isEmpty()) {
			entity.customName(Script.textFor(null, name));
			entity.setCustomNameVisible(true);
		}
		if (skin != null) script.platform().setSkin((Mannequin) entity, skin);
	}

	@Override
	Npc self() {
		return this;
	}

	/** Changes the name above the head. */
	public Npc name(String name) {
		this.name = name;
		if (name.isEmpty() && entity() != null) entity().customName(null);
		return update();
	}

	/** Gives them the skin of the player with this name. That player doesn't have to be on this server. */
	public Npc skin(String player) {
		if (!isPlayer) throw new IllegalStateException("Only an NPC that looks like a player can have a skin.");
		skin = player;
		return update();
	}

	/** Runs when a player right clicks or left clicks on them. */
	public Npc onClick(PlayerCallback code) {
		click = code;
		return this;
	}

	void clicked(Player player) {
		if (click != null) script.run("npc", () -> click.run(player));
	}

	/** Makes them look at the closest player, if there's one less than 10 blocks away. */
	public Npc lookAtPlayers() {
		looksAtPlayers = true;
		return this;
	}

	void look() {
		Entity entity = looksAtPlayers ? entity() : null;
		if (entity == null) return;
		Location eyes = entity instanceof LivingEntity living ? living.getEyeLocation() : entity.getLocation();
		Location target = eyes.getWorld().getPlayers().stream().filter(player -> player.getGameMode() != GameMode.SPECTATOR)
				.map(Player::getEyeLocation).filter(place -> place.distanceSquared(eyes) < SEES * SEES)
				.min(Comparator.comparingDouble(eyes::distanceSquared)).orElse(null);
		// When nobody is there, they look where they did at first.
		Location direction = target == null ? place() : eyes.clone().setDirection(target.subtract(eyes).toVector());
		float yaw = Location.normalizeYaw(direction.getYaw());
		if (yaw != Location.normalizeYaw(entity.getYaw()) || direction.getPitch() != entity.getPitch()) {
			entity.setRotation(yaw, direction.getPitch());
		}
	}
}
