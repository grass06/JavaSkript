import type { Block, Group, Text, Topic } from "./content.ts";

export interface Result {
	topic: Topic;
	/** The first line that has what you looked for, or how the topic starts. */
	line: string;
}

interface Entry {
	topic: Topic;
	name: string[];
	search: string[];
	lines: string[];
	text: string;
}

/** Prepares the search. The result finds the topics that have all of the words, with the best ones first. */
export function createSearch(groups: Group[]): (query: string) => Result[] {
	const entries = groups.flatMap(group => group.topics).map((topic): Entry => {
		const lines = topic.blocks.flatMap(linesOf).map(line => line.trim()).filter(line => line);
		return { topic, name: wordsOf(`${topic.group} ${topic.name}`), search: wordsOf(topic.search), lines, text: lines.join("\n").toLowerCase() };
	});
	return query => {
		const words = wordsIn(query);
		return entries
			.map(entry => ({ entry, scores: words.map(word => scoreOf(entry, word)) }))
			.filter(({ scores }) => scores.every(score => score > 0))
			.map(({ entry, scores }) => ({ entry, score: scores.reduce((sum, score) => sum + score, 0) }))
			.sort((a, b) => b.score - a.score)
			.map(({ entry }) => ({ topic: entry.topic, line: lineFor(entry, words) }));
	};
}

/** The words you look for. */
function wordsIn(query: string): string[] {
	return query.toLowerCase().split(/[\s/]+/).filter(word => word);
}

function scoreOf({ name, search, text }: Entry, word: string): number {
	if (name.includes(word)) return 100;
	if (name.some(part => part.startsWith(word))) return 80;
	if (name.some(part => part.includes(word))) return 60;
	const place = search.findIndex(part => part.startsWith(word));
	// The most important search words are at the front.
	if (place >= 0) return (search[place] === word ? 50 : 35) - Math.min(place, 10);
	return text.includes(word) ? 10 : 0;
}

function lineFor({ lines }: Entry, words: string[]): string {
	const has = (line: string) => (word: string) => line.toLowerCase().includes(word);
	const line = lines.find(line => words.length > 0 && words.every(has(line))) ?? lines.find(line => words.some(has(line))) ?? lines[0] ?? "";
	// There isn't much space, so what you looked for has to be near the start.
	const place = Math.min(...words.map(word => line.toLowerCase().indexOf(word)).filter(place => place >= 0));
	return place > 30 && place < Infinity ? `...${line.slice(line.lastIndexOf(" ", place - 8) + 1)}` : line;
}

/** Cuts a text around the words you looked for, so they can have another color. */
export function mark(text: string, query: string): { text: string; found: boolean }[] {
	const words = wordsIn(query).sort((a, b) => b.length - a.length).map(word => word.replace(/\W/g, "\\$&"));
	if (words.length === 0) return [{ text, found: false }];
	return text.split(new RegExp(`(${words.join("|")})`, "i")).map((part, index) => ({ text: part, found: index % 2 === 1 })).filter(part => part.text);
}

/** The words in a text, and for "EventTimer" also "event" and "timer". */
function wordsOf(text: string): string[] {
	return text.split(/[\s/]+/).flatMap(word => [word, ...word.split(/\.|(?<=[a-z])(?=[A-Z])/)]).map(word => word.toLowerCase());
}

function linesOf(block: Block): string[] {
	switch (block.type) {
		case "text": return [plain(block.parts)];
		case "list": return block.items.map(plain);
		case "names": return block.items.map(item => item.join(" "));
		case "tables": return block.tables.flatMap(table => [table.head, ...table.rows]).map(row => row.map(plain).join(" "));
		case "example": return (block.part ?? block.script).split("\n");
		case "mistake": return [...block.code.split("\n"), ...block.says.split("\n")];
		case "comparison": return block.rows.flatMap(row => [...row.skript.split("\n"), ...row.java.split("\n")]);
		case "chat": return [];
		case "file": return block.text.split("\n");
	}
}

/** Text without its links and bold parts. */
export function plain(parts: Text[]): string {
	return parts.map(part => (typeof part === "string" ? part : part.type === "code" ? part.text : plain(part.parts))).join("");
}
