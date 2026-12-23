package dev.scriptjava.internal;

/**
 * One thing that's wrong with a script's code.
 *
 * @param line counted from 1, or 0 when it isn't about one place in the file
 * @param column counted from 1
 * @param sourceLine the line of the file it's about
 */
public record CompileError(int line, int column, String message, String sourceLine) {}
