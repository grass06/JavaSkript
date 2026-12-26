package dev.scriptjava;

import java.util.List;
import java.util.SequencedMap;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;

/**
 * A window with code in it that someone can change.
 *
 * @param lines what it says above the code
 * @param code null when it only asks something. Then the buttons get an empty text
 * @param buttons what each of them does with the code. Every one has to show another window or close this one. Escape
 *     presses the last one
 */
record CodeWindow(String title, List<Component> lines, String code, SequencedMap<String, Consumer<String>> buttons) {}
