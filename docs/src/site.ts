import groups from "virtual:content";
import type { Topic } from "./content.ts";
import { createSearch } from "./search.ts";

export { groups };
export const topics = groups.flatMap(group => group.topics);
export const examples = topics.flatMap(topic => topic.blocks).reduce((sum, block) => sum + (block.type === "example" ? 1 : block.type === "comparison" ? block.rows.length : 0), 0);
export const search = createSearch(groups);

export const GITHUB = "https://github.com/grass06/script.java";
export const DOWNLOAD = `${GITHUB}/releases/latest`;

const paths = new Map(topics.map(topic => [topic.path, topic]));

export function topicAt(path: string): Topic | undefined {
	return paths.get(path);
}

/** Where an address leads that has no page of its own. "/events" is where the events start. */
export function forward(path: string): string {
	return groups.find(group => path === `/${group.name}`)?.topics[0]?.path ?? path;
}
