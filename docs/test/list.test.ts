import assert from "node:assert/strict";
import { test } from "node:test";
import { parseContent } from "../src/content.ts";
import { markedRow } from "../src/list.ts";

const groups = parseContent({
	start: "# start\n\nS.\n\n## install\n\nA.\n\n## manage\n\nB.\n",
	events: "# events\n\nE.\n\n## cancel\n\nC.\n\n## list\n\nD.\n",
});
const row = (path: string, ...open: string[]) => markedRow(groups, name => open.includes(name), groups.flatMap(group => group.topics).find(topic => topic.path === path)!);

test("the marker is at the topic", () => {
	assert.equal(row("/start/install", "start"), 1);
	assert.equal(row("/start/manage", "start", "events"), 2);
	assert.equal(row("/events/list", "events"), 3);
	assert.equal(row("/events/list", "start", "events"), 5);
});

test("or at its group, when that one is closed", () => {
	assert.equal(row("/start/manage"), 0);
	assert.equal(row("/events/list", "start"), 3);
});
