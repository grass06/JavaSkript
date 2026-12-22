import type { Group, Topic } from "./content.ts";

/** Which row of the list has the marker: the one of the topic, or of its group when that one is closed. */
export function markedRow(groups: Group[], isOpen: (group: string) => boolean, topic: Topic): number {
	let row = 0;
	for (const group of groups) {
		const topics = isOpen(group.name) ? group.topics : [];
		if (group.name === topic.group) return row + topics.indexOf(topic) + 1;
		row += 1 + topics.length;
	}
	throw new Error(`${topic.path} isn't in the list`);
}
