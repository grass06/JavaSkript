import assert from "node:assert/strict";
import { test } from "node:test";
import { parseContent } from "../src/content.ts";
import { createSearch, mark } from "../src/search.ts";

const search = createSearch(parseContent({
	events: "# events\n\nE.\n\n## cancel\n\n<!-- search: stop prevent -->\n\nStops it.\n\n```java\nevent.setCancelled(true);\n```\n\n"
		+ "## list\n\n<!-- search: jump -->\n\nAll of them.\n\n| A player... | |\n|---|---|\n| `PlayerJumpEvent` | jumps |\n",
	time: "# time\n\nT.\n\n## cooldown\n\n<!-- search: wait again -->\n\nWait a bit.\n\n## later\n\n<!-- search: delay wait -->\n\nOnly the code inside waits. It's no cooldown.\n",
	scripts: "# scripts\n\nS.\n\n## EventTimer.java\n\n<!-- search: bossbar -->\n\nA bar. You can stop it.\n",
}));
const names = (words: string) => search(words).map(result => `${result.topic.group}/${result.topic.name}`);

test("the name counts most, then the search words, then the text", () => {
	assert.deepEqual(names("cooldown"), ["time/cooldown", "time/later"]);
	assert.deepEqual(names("stop"), ["events/cancel", "scripts/EventTimer.java"]);
});

test("a search word counts more when it's further to the front", () => {
	assert.deepEqual(names("wait"), ["time/cooldown", "time/later"]);
	assert.deepEqual(names("jump"), ["events/list"]);
});

test("the start of a word is enough, and capitals don't matter", () => {
	assert.deepEqual(names("COOL"), ["time/cooldown", "time/later"]);
	assert.deepEqual(names("timer"), ["scripts/EventTimer.java"]);
});

test("all words have to be there", () => {
	assert.deepEqual(names("events cancel"), ["events/cancel"]);
	assert.deepEqual(names("cooldown cancel"), []);
	assert.deepEqual(names("events/cancel"), ["events/cancel"]);
});

test("nothing typed finds everything in order", () => {
	assert.deepEqual(names("  "), ["events/cancel", "events/list", "time/cooldown", "time/later", "scripts/EventTimer.java"]);
});

test("the result says where it was found", () => {
	assert.equal(search("setcancelled")[0]!.line, "event.setCancelled(true);");
	assert.equal(search("playerjump")[0]!.line, "PlayerJumpEvent jumps");
	assert.equal(search("cancel")[0]!.line, "event.setCancelled(true);");
	assert.equal(search("prevent")[0]!.line, "Stops it.");
});

test("a long line is cut in front of what was found", () => {
	const long = createSearch(parseContent({ start: `# start\n\nS.\n\n## a\n\n${"many words ".repeat(8)}and here is the needle in the hay.\n` }));
	assert.equal(long("needle")[0]!.line, "...is the needle in the hay.");
	assert.ok(long("many")[0]!.line.startsWith("many words many words"));
	assert.ok(long("")[0]!.line.startsWith("many words"));
});

test("the words that were found are marked", () => {
	assert.deepEqual(mark("event.setCancelled(true);", "SetC true"), [
		{ text: "event.", found: false }, { text: "setC", found: true }, { text: "ancelled(", found: false }, { text: "true", found: true }, { text: ");", found: false },
	]);
	assert.deepEqual(mark("cooldown", "cool cooldown"), [{ text: "cooldown", found: true }]);
	assert.deepEqual(mark("a (b)", "(b"), [{ text: "a ", found: false }, { text: "(b", found: true }, { text: ")", found: false }]);
	assert.deepEqual(mark("nothing", " "), [{ text: "nothing", found: false }]);
});
