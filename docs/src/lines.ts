import type { Example } from "./content.ts";
import { highlight, type Piece } from "./highlight.ts";

/**
 * The lines of a short example, and the ones around it in the whole script. It doesn't have the two tabs
 * here that it gets in there. When the example is a whole script, there's nothing around it.
 */
export function exampleLines({ part, script }: Example): { before: Piece[][]; lines: Piece[][]; after: Piece[][] } {
	const all = inLines(highlight(script, "java"));
	if (part === undefined) return { before: [], lines: all, after: [] };
	const end = all.length - 2, start = end - part.split("\n").length;
	return { before: all.slice(0, start), lines: all.slice(start, end).map(withoutTabs), after: all.slice(end) };
}

/** Cuts pieces where a line ends. */
export function inLines(pieces: Piece[]): Piece[][] {
	const lines: Piece[][] = [[]];
	for (const { kind, text } of pieces) {
		for (const [index, part] of text.split("\n").entries()) {
			if (index > 0) lines.push([]);
			if (part) lines.at(-1)!.push({ kind, text: part });
		}
	}
	return lines;
}

function withoutTabs([first, ...others]: Piece[]): Piece[] {
	if (!first) return [];
	const text = first.text.replace(/^\t\t/, "");
	return text ? [{ ...first, text }, ...others] : others;
}

/**
 * In a console all letters are equally wide, but not on the page. So a ^ comes with the text
 * that is above the space in front of it, and the page makes that text invisible.
 */
export function consoleLines(says: string): { below: string; text: string }[] {
	const lines = says.split("\n");
	return lines.map((text, index) => {
		const place = /^ +\^$/.test(text) ? text.length - 1 : 0;
		return { below: place ? (lines[index - 1] ?? "").slice(0, place).padEnd(place) : "", text: text.slice(place) };
	});
}
