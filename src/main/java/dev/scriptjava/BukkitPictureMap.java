package dev.scriptjava;

import dev.scriptjava.internal.MapPixels;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;

/** Draws on a map of the server. */
final class BukkitPictureMap extends MapRenderer implements PictureMap {
	/** No map of a player shows this place, so it tells which ones are for pictures. The server saves it. */
	private static final int NOWHERE = 1_999_999_999;

	private final MapView view;
	private byte[] pixels = new byte[MapPixels.SIZE * MapPixels.SIZE];
	/** Null until someone sees it. */
	private MapCanvas canvas;

	/** @param id the number that it had before, or null */
	BukkitPictureMap(Integer id) {
		MapView before = id == null ? null : find(id);
		// In a new world, the numbers start again. Then this can be the map of a player.
		view = before != null && before.getCenterX() == NOWHERE ? before : create();
		for (MapRenderer other : view.getRenderers()) if (!(other instanceof BukkitPictureMap)) view.removeRenderer(other);
		view.addRenderer(this);
	}

	@SuppressWarnings("deprecation")
	private static MapView find(int id) {
		return Bukkit.getMap(id);
	}

	private static MapView create() {
		MapView view = Bukkit.createMap(Bukkit.getWorlds().getFirst());
		view.setCenterX(NOWHERE);
		view.setCenterZ(NOWHERE);
		view.setTrackingPosition(false);
		view.setLocked(true);
		return view;
	}

	@Override
	public int id() {
		return view.getId();
	}

	@Override
	public void show(byte[] pixels) {
		this.pixels = pixels;
		if (canvas != null) draw();
	}

	/** The server asks again and again, but only what changed is sent. */
	@Override
	public void render(MapView view, MapCanvas canvas, Player player) {
		if (this.canvas == canvas) return;
		this.canvas = canvas;
		draw();
	}

	@SuppressWarnings("deprecation")
	private void draw() {
		for (int i = 0; i < pixels.length; i++) canvas.setPixel(i % MapPixels.SIZE, i / MapPixels.SIZE, pixels[i]);
	}

	@Override
	public ItemStack item(Component name) {
		ItemStack item = ItemStack.of(Material.FILLED_MAP);
		item.editMeta(MapMeta.class, meta -> {
			meta.setMapView(view);
			if (name != null) meta.itemName(name);
		});
		return item;
	}

	@Override
	public void stop() {
		view.removeRenderer(this);
	}
}
