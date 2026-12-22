// Turns messages like "<green>Hi" into what players see. It knows the tags that the previews use.

export interface MessageStyle {
	color?: string;
	bold?: boolean;
	italic?: boolean;
	underlined?: boolean;
	struck?: boolean;
	click?: { action: string; value: string };
	/** What shows up when a player points at it. That's a message too. */
	hint?: string;
}

export interface MessagePart extends MessageStyle {
	text: string;
}

export const COLORS: Record<string, string> = {
	black: "#000000", dark_blue: "#0000AA", dark_green: "#00AA00", dark_aqua: "#00AAAA", dark_red: "#AA0000", dark_purple: "#AA00AA", gold: "#FFAA00", gray: "#AAAAAA",
	dark_gray: "#555555", blue: "#5555FF", green: "#55FF55", aqua: "#55FFFF", red: "#FF5555", light_purple: "#FF55FF", yellow: "#FFFF55", white: "#FFFFFF",
};
const STYLES: Record<string, MessageStyle> = { bold: { bold: true }, italic: { italic: true }, underlined: { underlined: true }, strikethrough: { struck: true } };
/** These are tags in the game too, so showing them as text would be wrong. */
const NOT_HERE = new Set(["obfuscated", "reset", "newline", "key", "lang", "insertion", "font", "selector", "score", "nbt", "transition", "pride", "sprite", "head", "shadow"]);

const TAG = /<(\/?)(#[0-9a-f]{6}|[a-z_]+)((?::(?:'[^']*'|"[^"]*"|[^:'"<>]+))*)>/gi;

interface Tag {
	name: string;
	/** What it does with the letter at a place, when it has this many. */
	style: (index: number, length: number) => MessageStyle;
	inside: (Tag | string)[];
}

export function parseMessage(message: string): MessagePart[] {
	const root: Tag = { name: "", style: () => ({}), inside: [] };
	const open = [root];
	const add = (part: Tag | string) => part && open.at(-1)!.inside.push(part);
	let end = 0;
	for (const match of message.matchAll(TAG)) {
		const [whole, closing, name, values] = match as unknown as [string, string, string, string];
		const args = [...values.matchAll(/:(?:'([^']*)'|"([^"]*)"|([^:]+))/g)].map(arg => arg[1] ?? arg[2] ?? arg[3]!);
		const style = styleOf(name.toLowerCase(), args);
		const opened = open.findLastIndex(tag => tag.name === name);
		if (closing ? opened < 1 : !style) continue; // Just text
		add(message.slice(end, match.index));
		end = match.index + whole.length;
		if (closing) {
			open.length = opened;
		} else {
			const tag: Tag = { name, style: style!, inside: [] };
			add(tag);
			open.push(tag);
		}
	}
	add(message.slice(end));
	return join(letters(root, {}));
}

/** What a tag like "<gold>" does, for showing the tag itself like that. */
export function styleOfTag(tag: string): MessageStyle | undefined {
	const name = /^<(\w+)>$/.exec(tag)?.[1] ?? "";
	if (Object.hasOwn(COLORS, name)) return { color: COLORS[name] };
	return Object.hasOwn(STYLES, name) ? STYLES[name] : undefined;
}

function styleOf(name: string, args: string[]): Tag["style"] | undefined {
	const color = COLORS[name] ?? (name.startsWith("#") ? name.toUpperCase() : undefined);
	if (color) return () => ({ color });
	if (STYLES[name]) return () => STYLES[name]!;
	if (name === "gradient") return (index, length) => ({ color: between(args[0]!, args[1]!, length > 1 ? index / (length - 1) : 0) });
	if (name === "rainbow") return (index, length) => ({ color: hue(index / length) });
	if (name === "click") return () => ({ click: { action: args[0]!, value: args[1]! } });
	if (name === "hover") return () => ({ hint: args[1]! });
	if (NOT_HERE.has(name)) throw new Error(`The preview can't show <${name}>`);
	return undefined;
}

/** Every letter by itself, because a gradient gives each one its own color. */
function letters(tag: Tag, outside: MessageStyle): MessagePart[] {
	const length = count(tag);
	const result: MessagePart[] = [];
	for (const part of tag.inside) {
		if (typeof part === "string") {
			for (const text of part) result.push({ text, ...outside, ...tag.style(result.length, length) });
		} else {
			result.push(...letters(part, { ...outside, ...tag.style(result.length, length) }));
		}
	}
	return result;
}

function count(tag: Tag): number {
	return tag.inside.reduce((sum, part) => sum + (typeof part === "string" ? [...part].length : count(part)), 0);
}

/** Puts letters that look the same back together. */
function join(parts: MessagePart[]): MessagePart[] {
	const look = ({ text, ...style }: MessagePart) => JSON.stringify(style);
	return parts.reduce<MessagePart[]>((joined, part) => {
		const last = joined.at(-1);
		if (last && look(last) === look(part)) last.text += part.text;
		else joined.push({ ...part });
		return joined;
	}, []);
}

function between(from: string, to: string, place: number): string {
	const part = (color: string, at: number) => parseInt(color.slice(at, at + 2), 16);
	return hex([1, 3, 5].map(at => Math.round(part(from, at) + (part(to, at) - part(from, at)) * place)));
}

function hue(turn: number): string {
	const light = (shift: number) => Math.min(1, Math.max(0, Math.abs(((turn * 6 + shift) % 6) - 3) - 1));
	return hex([0, 4, 2].map(shift => Math.floor(light(shift) * 255 + 1e-6)));
}

function hex(parts: number[]): string {
	return `#${parts.map(part => part.toString(16).padStart(2, "0")).join("").toUpperCase()}`;
}
