import type { Group, Topic } from "./content.ts";
import { plain } from "./search.ts";

/** "/script.java/scripts/Homes.html" becomes "/scripts/homes", and the first page is "/". */
export function pathIn(address: string, base: string): string {
	const path = address.slice(base.length - 1).toLowerCase().replace(/\/+$/, "").replace(/\.(html|java)$/, "");
	return path === "" || path === "/index" ? "/" : path;
}

export function titleOf(topic: Topic | undefined): string {
	return topic ? `${topic.group}/${topic.name} - script.java docs` : "script.java docs";
}

/** A line about a topic, for search engines and when someone shares a link. */
export function describe(topic: Topic, group: Group): string {
	const text = topic.blocks.find(block => block.type === "text");
	const line = text ? plain(text.parts) : group.about;
	return line.length <= 160 ? line : `${line.slice(0, line.lastIndexOf(" ", 157))}...`;
}
