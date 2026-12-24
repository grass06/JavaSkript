package dev.scriptjava;

import com.mojang.brigadier.LiteralMessage;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandExceptionType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

/** Why someone can't use a command like that. The message is for them, and Minecraft shows it in red. */
final class Refusal extends CommandSyntaxException {
	private static final CommandExceptionType TYPE = new CommandExceptionType() {};

	Refusal(String reason) {
		super(TYPE, new LiteralMessage(reason));
	}

	/** @param typed stopped after the word that's wrong. Minecraft points at it on a second line */
	Refusal(String reason, StringReader typed) {
		super(TYPE, new LiteralMessage(reason), typed.getString(), typed.getCursor());
	}
}
