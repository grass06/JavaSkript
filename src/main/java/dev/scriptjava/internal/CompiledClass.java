package dev.scriptjava.internal;

/**
 * What the compiler made of one class.
 *
 * @param file the file it's in, like "games/Parkour.java"
 */
public record CompiledClass(String file, byte[] bytes) {}
