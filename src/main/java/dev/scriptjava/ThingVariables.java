package dev.scriptjava;

import java.util.function.BiFunction;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataHolder;
import org.bukkit.persistence.PersistentDataType;

/** The variables that something carries along: they're text in its own data. So they go wherever it goes. */
final class ThingVariables extends AnyVariables {
	private static final NamespacedKey KEY = new NamespacedKey(Marks.NAMESPACE, "variables");
	/** The server can't save a longer text. */
	private static final int MOST_BYTES = 65535;

	/** Where the text is. It's null when there are no variables. */
	interface Place {
		String read();

		void write(String text);
	}

	private final Place place;

	ThingVariables(Place place) {
		this.place = place;
	}

	static ThingVariables of(PersistentDataHolder thing) {
		return of(thing, KEY);
	}

	/** @param key where they are in the data of the thing */
	static ThingVariables of(PersistentDataHolder thing, NamespacedKey key) {
		return new ThingVariables(new Place() {
			@Override
			public String read() {
				return thing.getPersistentDataContainer().get(key, PersistentDataType.STRING);
			}

			@Override
			public void write(String text) {
				if (text == null) thing.getPersistentDataContainer().remove(key);
				else thing.getPersistentDataContainer().set(key, PersistentDataType.STRING, text);
			}
		});
	}

	static ThingVariables of(ItemStack item) {
		return new ThingVariables(new Place() {
			@Override
			public String read() {
				return item.getPersistentDataContainer().get(KEY, PersistentDataType.STRING);
			}

			@Override
			public void write(String text) {
				if (item.isEmpty()) {
					throw new IllegalStateException(
							"Air can't have variables. Look first if there is an item: if (!item.isEmpty()) ...");
				}
				item.editPersistentDataContainer(data -> {
					if (text == null) data.remove(KEY);
					else data.set(KEY, PersistentDataType.STRING, text);
				});
			}
		});
	}

	@Override
	<T> T with(String name, BiFunction<Variables, String, T> code) {
		if (Variables.isMemoryOnly(name)) {
			throw new IllegalArgumentException("An item, entity, block, chunk or world saves all of its variables, so '" + name
					+ "' can't start with a -.");
		}
		Variables variables = new Variables();
		String text = place.read();
		if (text != null) variables.loadFromString(text);
		T result = code.apply(variables, name);
		if (variables.isDirty()) {
			String all = variables.isEmpty() ? null : variables.saveToString();
			if (all != null && bytes(all) > MOST_BYTES) {
				throw new IllegalStateException("'" + name + "' doesn't fit any more: all variables of one item, entity, block, chunk or world"
						+ " together can have about 65000 letters. Use vars.set(...) for big things.");
			}
			place.write(all);
		}
		return result;
	}

	/** In the way that Java writes text into files of Minecraft. */
	private static int bytes(String text) {
		return text.chars().map(letter -> letter > 0 && letter < 0x80 ? 1 : letter < 0x800 ? 2 : 3).sum();
	}
}
