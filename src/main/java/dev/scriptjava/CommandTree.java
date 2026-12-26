package dev.scriptjava;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.ParsedArgument;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.scriptjava.ArgumentType.Typed;
import dev.scriptjava.ArgumentType.Value;
import dev.scriptjava.CommandPattern.Part;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.argument.CustomArgumentType;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * All commands of a script with the same name, like "/home set" and "/home delete", as the tree that Minecraft wants: every
 * step is a word or an argument. Players' games get it too, and that's how they know what's right while someone types.
 */
final class CommandTree {
	/** For a command that doesn't say what follows: any words. */
	private static final Part ANYTHING = new Part("args", "", ArgumentType.TEXT, true);
	/** Takes no room on the screen. */
	private static final String INVISIBLE = "\u200c";

	private static final class Step {
		/** Null for the command's name. */
		final Part part;
		/** Its name in the tree. Arguments can't have the same one as something before them or next to them. */
		String id;
		final List<Step> next = new ArrayList<>();
		/** Every command that goes on from here, or stops here. */
		final List<RunningCommand> commands = new ArrayList<>();
		/** The one that can stop here, or null. */
		RunningCommand end;

		Step(Part part) {
			this.part = part;
		}

		boolean allows(CommandSender sender) {
			return commands.stream().anyMatch(command -> command.allows(sender));
		}
	}

	/** A word like "set" in "/home set". Minecraft itself also suggests it to people who can't use it. */
	private static final class Word extends LiteralArgumentBuilder<CommandSourceStack> {
		Word(String word) {
			super(word);
		}

		@Override
		public LiteralCommandNode<CommandSourceStack> build() {
			var node = new LiteralCommandNode<>(getLiteral(), getCommand(), getRequirement(), getRedirect(), getRedirectModifier(), isFork()) {
				@Override
				public CompletableFuture<Suggestions> listSuggestions(CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
					return canUse(context.getSource()) ? super.listSuggestions(context, builder) : Suggestions.empty();
				}

				/** The server uses a copy of it. */
				@Override
				public LiteralArgumentBuilder<CommandSourceStack> createBuilder() {
					return new Word(getLiteral()).requires(getRequirement()).executes(getCommand());
				}
			};
			getArguments().forEach(node::addChild);
			return node;
		}
	}

	/**
	 * Something that doesn't fit. Whoever typed it hears that when the command runs. Saying it earlier would be an error for
	 * other plugins that run the command, and someone just being offline shouldn't break those.
	 */
	private record Wrong(Refusal reason) implements Typed {
		@Override
		public Value find(CommandSourceStack source) throws Refusal {
			throw reason;
		}
	}

	/**
	 * Reads what was typed with our own type, while the player's game takes it for one of Minecraft's.
	 *
	 * @param alone whether no other argument can be in this place
	 */
	private record ServerType(ArgumentType type, com.mojang.brigadier.arguments.ArgumentType<Object> forGame, boolean alone,
			Platform platform) implements CustomArgumentType<Typed, Object> {
		@Override
		public Typed parse(StringReader typed) {
			throw new UnsupportedOperationException("The other one knows who's typing.");
		}

		@Override
		public <S> Typed parse(StringReader typed, S source) throws CommandSyntaxException {
			typed.skipWhitespace();
			try {
				return type.read(typed, source, platform);
			} catch (Refusal refusal) {
				if (!alone || !(type instanceof ArgumentType.OneWord)) throw refusal;
				return new Wrong(new Refusal(refusal.reason));
			}
		}

		@Override
		public com.mojang.brigadier.arguments.ArgumentType<Object> getNativeType() {
			return forGame;
		}
	}

	final String name;
	final List<RunningCommand> commands = new ArrayList<>();
	private final Platform platform;
	private final Step start = new Step(null);

	/** @param commands from old to new: the last one wins when two are the same */
	CommandTree(String name, List<RunningCommand> commands, Platform platform) {
		this.name = name;
		this.platform = platform;
		for (RunningCommand command : commands) {
			this.commands.removeIf(older -> older.options.parts().equals(command.options.parts()));
			this.commands.add(command);
		}
		this.commands.forEach(this::add);
		nameSteps(start, Set.of());
	}

	private void add(RunningCommand command) {
		// With a subcommand next to it, "/home ste" is more likely a typo than something for "/home".
		boolean anything = command.options.pattern == null && commands.size() == 1;
		List<Part> parts = anything ? List.of(ANYTHING) : command.options.parts();
		Step step = start;
		step.commands.add(command);
		for (Part part : parts) {
			if (part.optional()) step.end = command;
			step = stepAfter(step, part);
			step.commands.add(command);
		}
		step.end = command;
	}

	private static Step stepAfter(Step step, Part part) {
		for (Step next : step.next) {
			if (next.part.name().equals(part.name()) && Objects.equals(next.part.type(), part.type())) return next;
		}
		Step added = new Step(part);
		step.next.add(added);
		return added;
	}

	private static void nameSteps(Step step, Set<String> before) {
		Set<String> taken = new HashSet<>(before);
		for (Step next : step.next) if (next.part.isWord()) taken.add(next.part.name());
		for (Step next : step.next) {
			next.id = next.part.name();
			Set<String> path = new HashSet<>(before);
			if (!next.part.isWord()) {
				while (!taken.add(next.id)) next.id += INVISIBLE;
				path.add(next.id);
			}
			nameSteps(next, path);
		}
	}

	/** The name and the other names. */
	Set<String> names() {
		Set<String> names = new LinkedHashSet<>();
		names.add(name);
		for (RunningCommand command : commands) names.addAll(command.options.aliases);
		return names;
	}

	boolean allows(CommandSender sender) {
		return start.allows(sender);
	}

	/** What the server needs to know for one of the names. */
	LiteralCommandNode<CommandSourceStack> node(String label) {
		return build(LiteralArgumentBuilder.<CommandSourceStack>literal(label), start, List.of()).build();
	}

	/** @param path the steps that come before this one */
	private <B extends ArgumentBuilder<CommandSourceStack, B>> B build(B builder, Step step, List<Step> path) {
		List<Step> withThis = new ArrayList<>(path);
		withThis.add(step);
		builder.requires(source -> step.allows(source.getSender()));
		if (step.end != null) builder.executes(context -> run(step.end, withThis, context));
		for (Step next : step.next) {
			if (next.part.isWord()) {
				builder.then(build(new Word(next.id), next, withThis));
			} else {
				boolean alone = step.next.stream().filter(other -> !other.part.isWord()).count() == 1;
				builder.then(build(argument(next, alone), next, withThis));
			}
		}
		return builder;
	}

	@SuppressWarnings("unchecked")
	private RequiredArgumentBuilder<CommandSourceStack, Typed> argument(Step step, boolean alone) {
		ArgumentType type = step.part.type();
		var forGame = (com.mojang.brigadier.arguments.ArgumentType<Object>) type.forGame(platform, step.next.isEmpty());
		RequiredArgumentBuilder<CommandSourceStack, Typed> builder =
				RequiredArgumentBuilder.argument(step.id, new ServerType(type, forGame, alone, platform));
		return type.gameSuggests() ? builder : builder.suggests((context, suggestions) -> suggest(step, context, suggestions));
	}

	private static int run(RunningCommand command, List<Step> path, CommandContext<CommandSourceStack> context)
			throws CommandSyntaxException {
		CommandSender sender = command.checkUser(context.getSource());
		List<Value> values = new ArrayList<>();
		for (Step step : path) {
			if (step.part == null || step.part.isWord()) continue;
			values.add(context.getArgument(step.id, Typed.class).find(context.getSource()));
		}
		command.run(sender, values);
		return Command.SINGLE_SUCCESS;
	}

	private CompletableFuture<Suggestions> suggest(Step step, CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
		CommandSender sender = context.getSource().getSender();
		String line = builder.getInput();
		// Behind /execute this command isn't the first thing on the line.
		int nameEnd = context.getLastChild().getNodes().getFirst().getRange().getEnd();
		String[] words = line.substring(Math.min(nameEnd + 1, line.length())).split(" ", -1);
		String typed = words[words.length - 1];

		SuggestionsBuilder lastWord = builder.createOffset(line.length() - typed.length());
		for (String fits : suggest(step, sender, words)) {
			if (fits.toLowerCase(Locale.ROOT).startsWith(typed.toLowerCase(Locale.ROOT))) lastWord.suggest(fits);
		}
		return lastWord.buildFuture();
	}

	private List<String> suggest(Step step, CommandSender sender, String[] words) {
		List<RunningCommand> allowed = step.commands.stream().filter(command -> command.allows(sender)).toList();
		if (allowed.isEmpty()) return List.of();
		List<String> known = step.part.type().suggest(words[words.length - 1], platform);
		if (known != null) return known;
		List<RunningCommand> asked = allowed.stream().filter(command -> command.options.tabCallback != null).toList();
		if (!asked.isEmpty()) return asked.stream().flatMap(command -> command.suggest(sender, words).stream()).distinct().toList();
		return step.part == ANYTHING ? platform.playersSeenBy(sender).stream().map(Player::getName).toList() : List.of();
	}

	/**
	 * @param line something that didn't work, like "home ste"
	 * @return what to type, or null when Minecraft can say what's wrong
	 */
	Component help(String line, CommandSourceStack source) {
		CommandDispatcher<CommandSourceStack> onlyThis = new CommandDispatcher<>();
		onlyThis.getRoot().addChild(node(line.split(" ", 2)[0]));
		ParseResults<CommandSourceStack> parsed = onlyThis.parse(line, source);
		// This is when it shows the mistake itself.
		if (parsed.getReader().canRead() && parsed.getExceptions().size() == 1) return null;
		for (ParsedArgument<CommandSourceStack, ?> argument : parsed.getContext().getArguments().values()) {
			if (argument.getResult() instanceof Wrong wrong) return wrong.reason.reason;
		}
		List<ParsedCommandNode<CommandSourceStack>> nodes = parsed.getContext().getNodes();
		if (nodes.isEmpty()) return null;

		Step step = start;
		for (ParsedCommandNode<CommandSourceStack> node : nodes.subList(1, nodes.size())) {
			step = step.next.stream().filter(next -> next.id.equals(node.getNode().getName())).findFirst().orElseThrow();
		}
		List<String> usages = step.commands.stream().filter(command -> command.allows(source.getSender()))
				.map(command -> command.options.usage).distinct().toList();
		return Texts.USAGE.with("command", Plural.list(usages, Texts.OR.word()));
	}
}
