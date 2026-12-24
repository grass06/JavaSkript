package dev.scriptjava;

/** Minecraft's own types of arguments. They only exist on a running server, so the {@link Platform} has them. */
enum MinecraftType {
	PLAYER,
	PLAYERS,
	ENTITY,
	ENTITIES,
	LOCATION,
	ITEM,
	/** One word, with any characters. */
	WORD
}
