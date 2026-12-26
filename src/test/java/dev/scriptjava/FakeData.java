package dev.scriptjava;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataContainer;

/** The data that the server keeps with items and entities. */
final class FakeData implements InvocationHandler {
	private final Map<NamespacedKey, Object> values = new HashMap<>();
	private final PersistentDataContainer container = (PersistentDataContainer) Proxy.newProxyInstance(FakeData.class.getClassLoader(),
			new Class<?>[] {PersistentDataContainer.class}, this);

	PersistentDataContainer container() {
		return container;
	}

	FakeData copy() {
		FakeData copy = new FakeData();
		copy.values.putAll(values);
		return copy;
	}

	@Override
	public Object invoke(Object proxy, Method method, Object[] args) {
		return switch (method.getName()) {
			case "get" -> values.get((NamespacedKey) args[0]);
			case "has" -> values.containsKey((NamespacedKey) args[0]);
			case "set" -> {
				values.put((NamespacedKey) args[0], args[2]);
				yield null;
			}
			case "remove" -> {
				values.remove((NamespacedKey) args[0]);
				yield null;
			}
			case "getKeys" -> Set.copyOf(values.keySet());
			case "isEmpty" -> values.isEmpty();
			case "toString" -> values.toString();
			default -> throw new UnsupportedOperationException(method.toString());
		};
	}
}
