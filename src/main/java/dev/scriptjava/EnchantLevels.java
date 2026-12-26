package dev.scriptjava;

import io.papermc.paper.persistence.PersistentDataContainerView;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.SequencedMap;
import java.util.stream.Collectors;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/** Which enchantments of scripts an item has. It keeps them after a restart, as a text like "lightning 3 speed 1". */
final class EnchantLevels {
	private static final NamespacedKey KEY = new NamespacedKey(Marks.NAMESPACE, "enchants");

	private EnchantLevels() {}

	/** The levels by name, in the order in which they were added. */
	static SequencedMap<String, Integer> of(PersistentDataContainerView data) {
		SequencedMap<String, Integer> levels = new LinkedHashMap<>();
		String text = data.get(KEY, PersistentDataType.STRING);
		if (text == null) return levels;
		String[] words = text.split(" ");
		for (int i = 1; i < words.length; i += 2) {
			// Players in creative mode can write anything in there.
			if (words[i].matches("\\d{1,3}")) levels.put(words[i - 1], Integer.valueOf(words[i]));
		}
		return levels;
	}

	static void put(PersistentDataContainer data, Map<String, Integer> levels) {
		if (levels.isEmpty()) {
			data.remove(KEY);
			return;
		}
		data.set(KEY, PersistentDataType.STRING, levels.entrySet().stream().map(each -> each.getKey() + " " + each.getValue())
				.collect(Collectors.joining(" ")));
	}
}
