package dev.scriptjava.internal;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.bukkit.configuration.serialization.ConfigurationSerialization;
import org.yaml.snakeyaml.DumperOptions.FlowStyle;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.Mark;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.nodes.CollectionNode;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;
import org.yaml.snakeyaml.nodes.Tag;

/**
 * The text of a YAML file that people change by hand. Something new goes in between, and all the rest stays the way they
 * wrote it. A name with dots, like "messages.start", is a part inside a part.
 */
public final class SettingsText {
	private String text;
	/** Null when there's nothing in it. */
	private MappingNode root;

	/** @throws YAMLException when it isn't a list of names and values */
	public SettingsText(String text) {
		parse(text);
	}

	private void parse(String text) {
		Node node = PlainData.yaml().compose(new StringReader(text));
		if (node != null && !(node instanceof MappingNode)) throw new YAMLException("it has no names and values");
		this.root = (MappingNode) node;
		this.text = text;
	}

	public boolean has(String name) {
		return find(name) != null;
	}

	/**
	 * What's behind this name: text, a list or a map with more of them, or one of Bukkit's types. Also numbers are text,
	 * because YAML thinks that 20:00 is one. Null when there's nothing.
	 */
	public Object get(String name) {
		Node node = find(name);
		return node == null ? null : value(node);
	}

	private static Object value(Node node) {
		return switch (node) {
			case ScalarNode text -> text.getTag().equals(Tag.NULL) ? null : text.getValue();
			case SequenceNode list -> {
				List<Object> items = new ArrayList<>();
				for (Node item : list.getValue()) items.add(value(item));
				yield items;
			}
			case MappingNode map when child(map, ConfigurationSerialization.SERIALIZED_TYPE_KEY) != null ->
					PlainData.toValue(new WithNumbers().read(map));
			case MappingNode map -> {
				Map<Object, Object> items = new LinkedHashMap<>();
				for (NodeTuple item : map.getValue()) items.put(value(item.getKeyNode()), value(item.getValueNode()));
				yield items;
			}
			default -> throw new YAMLException("Unknown: " + node);
		};
	}

	/** Bukkit's types want real numbers. */
	private static final class WithNumbers extends SafeConstructor {
		WithNumbers() {
			super(new LoaderOptions());
		}

		Object read(Node node) {
			return constructDocument(node);
		}
	}

	private Node find(String name) {
		Node node = root;
		for (String part : name.split("\\.")) {
			node = node instanceof MappingNode map ? child(map, part) : null;
		}
		return node;
	}

	/** When a name is there twice, the last one counts. */
	private static Node child(MappingNode map, String name) {
		for (NodeTuple item : map.getValue().reversed()) {
			if (item.getKeyNode() instanceof ScalarNode key && key.getValue().equals(name)) return item.getValueNode();
		}
		return null;
	}

	/**
	 * Adds something below what's already in that part.
	 *
	 * @param value what {@link PlainData#of} gives
	 * @param comment lines to write above it
	 * @return false when there's no room for it, because someone wrote the part around it on one line
	 */
	public boolean add(String name, Object value, String... comment) {
		String[] parts = name.split("\\.");
		MappingNode around = root;
		int depth = 0;
		while (around != null && depth < parts.length - 1) {
			Node next = child(around, parts[depth]);
			if (next == null) break;
			if (!(next instanceof MappingNode map)) return false;
			around = map;
			depth++;
		}
		if (around != null && !hasLines(around)) return false;

		String lineEnd = text.contains("\r\n") ? "\r\n" : "\n";
		String before = text.isEmpty() || text.endsWith("\n") ? text : text + lineEnd;
		int place = depth == 0 ? before.length() : startOfLine(before, lineAfter(around));
		String indent = " ".repeat(around == null ? 0 : around.getValue().getFirst().getKeyNode().getStartMark().getColumn());
		List<String> lines = new ArrayList<>();
		if (depth == 0 && !before.isBlank()) lines.add("");
		for (; depth < parts.length - 1; depth++) {
			lines.add(indent + parts[depth] + ":");
			indent += "  ";
		}
		String deepest = indent;
		Stream.of(comment).flatMap(String::lines).forEach(line -> lines.add(deepest + "# " + line));
		PlainData.toYaml(Map.of(parts[depth], value)).lines().forEach(line -> lines.add(deepest + line));

		String old = text;
		try {
			parse(before.substring(0, place) + lines.stream().map(line -> line + lineEnd).collect(Collectors.joining()) + before.substring(place));
			if (has(name)) return true;
		} catch (YAMLException ignored) {
			// Someone wrote it in a way that this doesn't understand.
		}
		parse(old);
		return false;
	}

	private static boolean hasLines(CollectionNode<?> node) {
		return node.getFlowStyle() != FlowStyle.FLOW && !node.getValue().isEmpty();
	}

	/** The number of the line below everything in it. */
	private static int lineAfter(Node node) {
		return switch (node) {
			case MappingNode map when hasLines(map) -> lineAfter(map.getValue().getLast().getValueNode());
			case SequenceNode list when hasLines(list) -> lineAfter(list.getValue().getLast());
			default -> {
				Mark end = node.getEndMark();
				// A text below a | ends where the next line starts.
				boolean endsBelow = end.getColumn() == 0 && end.getLine() > node.getStartMark().getLine();
				yield endsBelow ? end.getLine() : end.getLine() + 1;
			}
		};
	}

	private static int startOfLine(String text, int line) {
		int place = 0;
		for (int i = 0; i < line && place < text.length(); i++) place = text.indexOf('\n', place) + 1;
		return place;
	}

	@Override
	public String toString() {
		return text;
	}
}
