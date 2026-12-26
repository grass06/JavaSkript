import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { marked, type Token, type Tokens } from "marked";

// Reads docs/content when the site is built. The page itself only gets the result.

export type Text = string | { type: "code"; text: string } | { type: "bold"; parts: Text[] } | { type: "link"; to: string; parts: Text[] };

export interface Table {
	head: Text[][];
	rows: Text[][][];
}

/** A whole script, or a part of one that goes in load(). The part is in the script too. */
export interface Example {
	type: "example";
	name: string;
	part?: string;
	script: string;
}

export type Block =
	| { type: "text"; parts: Text[] }
	| { type: "list"; ordered: boolean; items: Text[][] }
	| { type: "names"; items: string[][] }
	| { type: "tables"; tables: Table[] }
	| Example
	| { type: "mistake"; code: string; says: string }
	| { type: "comparison"; rows: { skript: string; java: string }[] }
	| { type: "chat"; lines: string[] }
	| { type: "file"; name: string; language: FileLanguage; text: string };

type FileLanguage = "gradle" | "java" | "yaml";

export interface Topic {
	group: string;
	name: string;
	path: string;
	/** Words that people may look for, but that aren't in the text. */
	search: string;
	blocks: Block[];
}

export interface Group {
	name: string;
	about: string;
	topics: Topic[];
}

/** The groups in the order they have on the page. Each one is a file. */
const GROUPS = ["start", "script", "messages", "events", "commands", "time", "variables", "players", "world", "items", "textures", "games", "server", "scripts", "errors"];

export function readContent(folder: string): Group[] {
	const files = readdirSync(folder).sort();
	if (files.join() !== GROUPS.map(group => `${group}.md`).sort().join()) throw new Error(`GROUPS in content.ts doesn't fit these files: ${files.join(", ")}`);
	return parseContent(Object.fromEntries(GROUPS.map(group => [group, readFileSync(join(folder, `${group}.md`), "utf8")])));
}

export function parseContent(files: Record<string, string>): Group[] {
	const sections = Object.entries(files).map(([group, text]) => split(group, text));
	// The links in the files are the ones that also work on GitHub, like "scripts.md#eventtimerjava".
	const paths = new Map(sections.flatMap(({ group, topics }) => topics.map(({ name }) => [`${group}.md#${name.toLowerCase().replace(/[^\w -]/g, "").replaceAll(" ", "-")}`, pathOf(group, name)])));
	return sections.map(({ group, about, topics }) => ({
		name: group,
		about,
		topics: topics.map(({ name, search, tokens }) => {
			const fail = (problem: string) => new Error(`${group}.md, ${name}: ${problem}`);
			const link = (to: string) => {
				if (/^https?:/.test(to)) return to;
				const path = paths.get(to.startsWith("#") ? `${group}.md${to}` : to);
				if (!path) throw fail(`the link to ${to} leads nowhere`);
				return path;
			};
			return { group, name, path: pathOf(group, name), search, blocks: toBlocks(tokens, className(`${group} ${name}`), link, fail) };
		}),
	}));
}

interface Section {
	group: string;
	about: string;
	topics: { name: string; search: string; tokens: Token[] }[];
}

/** Cuts a file at its headings. */
function split(group: string, text: string): Section {
	const section: Section = { group, about: "", topics: [] };
	for (const token of marked.lexer(text)) {
		const topic = section.topics.at(-1);
		if (token.type === "space" || (token.type === "heading" && token.depth === 1)) continue;
		if (token.type === "heading" && token.depth === 2) section.topics.push({ name: token.text, search: "", tokens: [] });
		else if (!topic) section.about += token.raw.trim().replaceAll("`", "");
		else if (token.type === "html" && token.raw.startsWith("<!-- search: ")) topic.search = token.raw.trim().slice(13, -4);
		else topic.tokens.push(token);
	}
	return section;
}

/** "events" and "who did it" become "/events/who-did-it", and "Homes.java" becomes "homes". */
function pathOf(group: string, name: string): string {
	return `/${group}/${name.replace(/\.java$/, "").toLowerCase().replaceAll(" ", "-")}`;
}

/** "events who did it" becomes "EventsWhoDidIt". The tests give their scripts the same names. */
function className(topic: string): string {
	return topic.replace(/(?:^|\W+)(\w)/g, (_, letter: string) => letter.toUpperCase());
}

/** The file that a short example has to be in. */
export function wholeScript(name: string, part: string): string {
	return `public class ${name} extends Script {\n\t@Override\n\tpublic void load() {\n${part.replace(/^(?=.)/gm, "\t\t")}\n\t}\n}`;
}

function toBlocks(tokens: Token[], name: string, link: (to: string) => string, fail: (problem: string) => Error): Block[] {
	const blocks: Block[] = [];
	let examples = 0;
	const texts = (list: Token[]) => toTexts(list, link, fail);
	const code = (token: Token | undefined, kind: string) => (token?.type === "code" && token.lang === kind ? (token as Tokens.Code).text : undefined);

	for (let i = 0; i < tokens.length; i++) {
		const token = tokens[i]!, last = blocks.at(-1);
		if (token.type === "paragraph") {
			blocks.push({ type: "text", parts: texts(token.tokens ?? []) });
		} else if (token.type === "list") {
			const list = token as Tokens.List;
			const items = list.items.map(item => texts(item.tokens.flatMap(part => ("tokens" in part && part.tokens) || [part])));
			const names = items.map(item => item.filter(part => part !== " ").flatMap(part => (typeof part === "object" && part.type === "code" ? part.text : [undefined])));
			if (names.flat().includes(undefined)) blocks.push({ type: "list", ordered: list.ordered, items });
			else blocks.push({ type: "names", items: names as string[][] });
		} else if (token.type === "table") {
			const { header, rows } = token as Tokens.Table;
			const table = { head: header.map(cell => texts(cell.tokens)), rows: rows.map(row => row.map(cell => texts(cell.tokens))) };
			if (last?.type === "tables") last.tables.push(table);
			else blocks.push({ type: "tables", tables: [table] });
		} else if (token.type === "code") {
			const { lang = "", text } = token as Tokens.Code;
			const [, language, file] = /^(gradle|java|yaml) (\S+\.\w+)$/.exec(lang) ?? [];
			if (file) {
				blocks.push({ type: "file", name: file, language: language as FileLanguage, text });
			} else if (lang === "java") {
				const whole = /public class (\w+) extends Script/.exec(text)?.[1];
				const short = name + (++examples === 1 ? "" : examples);
				blocks.push(whole ? { type: "example", name: `${whole}.java`, script: text } : { type: "example", name: `${short}.java`, part: text, script: wholeScript(short, text) });
			} else if (lang === "java wrong") {
				const says = code(tokens[++i], "text");
				if (says === undefined) throw fail("what does the console say about the mistake?");
				blocks.push({ type: "mistake", code: text, says });
			} else if (lang === "skript") {
				const java = code(tokens[++i], "java");
				if (java === undefined) throw fail("there has to be Java after the Skript");
				if (last?.type === "comparison") last.rows.push({ skript: text, java });
				else blocks.push({ type: "comparison", rows: [{ skript: text, java }] });
			} else if (lang === "chat") {
				blocks.push({ type: "chat", lines: text.split("\n") });
			} else {
				throw fail(`the page can't show code of the kind "${lang}"`);
			}
		} else if (token.type !== "space") {
			throw fail(`the page can't show a ${token.type}`);
		}
	}
	return blocks;
}

function toTexts(tokens: Token[], link: (to: string) => string, fail: (problem: string) => Error): Text[] {
	const texts: Text[] = [];
	for (const token of tokens) {
		if (token.type === "codespan") texts.push({ type: "code", text: token.text });
		else if (token.type === "strong") texts.push({ type: "bold", parts: toTexts(token.tokens ?? [], link, fail) });
		else if (token.type === "link") texts.push({ type: "link", to: link(token.href), parts: toTexts(token.tokens ?? [], link, fail) });
		else if (token.type !== "text" && token.type !== "escape") throw fail(`the page can't show a ${token.type}`);
		else if (typeof texts.at(-1) === "string") texts[texts.length - 1] += token.text;
		else texts.push(token.text);
	}
	return texts;
}
