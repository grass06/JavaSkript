package dev.scriptjava;

import com.mojang.brigadier.LiteralMessage;
import com.mojang.brigadier.Message;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandExceptionType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.papermc.paper.command.brigadier.MessageComponentSerializer;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;

/** Why someone can't use a command like that. The message is for them, and Minecraft shows it in red. */
final class Refusal extends CommandSyntaxException {
	private static final CommandExceptionType TYPE = new CommandExceptionType() {};

	final Component reason;

	Refusal(Component reason) {
		super(TYPE, message(reason));
		this.reason = reason;
	}

	/** @param typed stopped after the word that's wrong. Minecraft points at it on a second line */
	Refusal(Component reason, StringReader typed) {
		super(TYPE, message(reason), typed.getString(), typed.getCursor());
		this.reason = reason;
	}

	/** In tests there's no server. */
	private static Message message(Component reason) {
		return Bukkit.getServer() == null ? new LiteralMessage(Script.plain(reason)) : MessageComponentSerializer.message().serialize(reason);
	}
}
