package dev.scriptjava;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** What a player filled in a {@link Form}, by the names of the questions. */
public final class Answers {
	/** Text, whole numbers and booleans. */
	private final Map<String, Object> values;

	Answers(Map<String, Object> values) {
		this.values = values;
	}

	/** What they typed or chose. Put {@code escape} around it before you send it to others. */
	public String text(String name) {
		return get(name, String.class, "text");
	}

	/** Where they put a slider. */
	public int number(String name) {
		return get(name, Integer.class, "number");
	}

	/** Whether a checkbox is on. */
	public boolean checked(String name) {
		return get(name, Boolean.class, "checked");
	}

	private <T> T get(String name, Class<T> type, String getter) {
		Object value = values.get(name);
		if (value == null) {
			List<String> names = values.keySet().stream().map(each -> '"' + each + '"').toList();
			throw new IllegalArgumentException("There's nothing called \"" + name + "\" in this form"
					+ (names.isEmpty() ? "." : ", only " + Plural.list(names, "and") + "."));
		}
		if (type.isInstance(value)) return type.cast(value);
		String right = value instanceof String ? "text" : value instanceof Integer ? "number" : "checked";
		throw new IllegalArgumentException("\"" + name + "\" isn't for answers." + getter + ". Use answers." + right + "(\"" + name + "\").");
	}

	/** Like "who=Steve amount=5", for {@code log(answers)}. */
	@Override
	public String toString() {
		return values.entrySet().stream().map(entry -> entry.getKey() + "=" + entry.getValue()).collect(Collectors.joining(" "));
	}
}
