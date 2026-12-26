// The colors in code. They're the same as in the in-game editor.

export type Language = "java" | "skript" | "gradle" | "yaml";

/** A piece of code. The kind is also the name of its color in style.css, and it's empty for the normal one. */
export interface Piece {
	kind: string;
	text: string;
}

const JAVA = /(?<comment>\/\/.*|\/\*[^]*?\*\/)|(?<string>"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])+')|(?<annotation>@\w+)|(?<number>\b\d[\d_]*(?:\.\d+)?[fFdDL]?\b)|(?<name>[A-Za-z_]\w*)/g;
const SKRIPT = /(?<comment>#.*)|(?<string>"[^"]*")|(?<variable>\{[^}]*\})|(?<number>\b\d+(?:\.\d+)?%?)|(?<=^\t*)(?:(?<structure>on|command|trigger|every)|(?<keyword>if|loop|chance|stop)|(?<effect>[a-z]+))\b/gm;
/** Everything behind a name is a string, unless it's only a number or true/false. */
const YAML = /(?<comment>(?<=^|\s)#.*)|(?<variable>(?<=^[ \t-]*)\w[\w -]*(?=:(?:\s|$)))|(?:(?<=: |- )(?:(?<number>-?\d+(?:\.\d+)?)|(?<keyword>true|false))$)|(?<string>(?<=: |- )[^\s#].*)/gm;
const TAG = /(?<tag><(?:[^<>']|'[^']*')+>|&[0-9a-fk-or])/g;

const KEYWORDS = words(`abstract boolean break byte case catch char class continue default do double else enum extends false
	final finally float for if implements import instanceof int interface long new null package private protected public
	record return short static super switch this throw true try void while`);
/** What every script has. */
const OWN = words(`setting on command playerCommand later every repeat everyDay steps pause pauseUntil async sync ticks seconds minutes hours
	menu storage askForItems trades customItem customEnchant customMob ask form confirm standStill area paste hologram npc sidebar hideSidebar bossBar hideBossBar tabList nameTag resetNameTag skin resetSkin putAway giveBack game sendToServer permissions recipe furnaceRecipe
	placeholder placeholders broadcast send actionBar title book sound effect texture icon bigIcon background text plain escape money onCooldown cooldownLeft resetCooldown timeText
	random chance world emptyWorld flatWorld normalWorld copyWorld deleteWorld terrain customBiome noise line circle sphere particles picture player players console item head firework log name plugin vars fetch request urlEncode discord`);

function words(text: string): Set<string> {
	return new Set(text.split(/\s+/));
}

export function highlight(code: string, language: Language): Piece[] {
	return cut(code, { java: JAVA, gradle: JAVA, skript: SKRIPT, yaml: YAML }[language], "");
}

/** Cuts text into pieces. The name of the group that matches is the kind. */
function cut(text: string, pattern: RegExp, other: string): Piece[] {
	const pieces: Piece[] = [];
	let end = 0;
	const add = (kind: string, piece: string) => {
		if (kind === "string" && pattern !== TAG) pieces.push(...cut(piece, TAG, "string"));
		else if (piece) pieces.push({ kind, text: piece });
	};
	for (const match of text.matchAll(pattern)) {
		const kind = Object.entries(match.groups!).find(([, piece]) => piece !== undefined)![0];
		add(other, text.slice(end, match.index));
		end = match.index + match[0].length;
		add(kind === "name" ? kindOfName(match[0], text.slice(0, match.index), text.slice(end)) : kind, match[0]);
	}
	add(other, text.slice(end));
	return pieces;
}

/** What a name in Java is, going by how it's written and what's around it. */
function kindOfName(name: string, before: string, after: string): string {
	if (KEYWORDS.has(name)) return "keyword";
	const called = /^\s*\(/.test(after);
	if (OWN.has(name) && !/[.\w]$/.test(before) && (called || (name === "vars" && after.startsWith(".")))) return "own";
	if (/^[A-Z]/.test(name)) return /^[A-Z][A-Z0-9_]+$/.test(name) ? "constant" : "type";
	return called || before.endsWith("::") ? "function" : "";
}
