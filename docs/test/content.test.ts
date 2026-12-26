import assert from "node:assert/strict";
import { resolve } from "node:path";
import { test } from "node:test";
import { parseContent, readContent, wholeScript } from "../src/content.ts";

const parse = (text: string) => parseContent({ events: `# events\n\nAbout events.\n\n## who did it\n\n${text}` })[0]!.topics[0]!;
const blocks = (text: string) => parse(text).blocks;

test("a file is a group, and every ## in it is a topic", () => {
	const groups = parseContent({
		events: "# events\n\nWhen something happens.\n\n## who did it\n\n<!-- search: attacker killer -->\n\nHi.\n\n## list\n\nAll.\n",
		scripts: "# scripts\n\n`Whole` ones.\n\n## EventTimer.java\n\nA bar.\n",
	});
	assert.deepEqual(groups.map(group => [group.name, group.about, group.topics.length]), [["events", "When something happens.", 2], ["scripts", "Whole ones.", 1]]);
	const [who, list] = groups[0]!.topics;
	assert.deepEqual([who!.group, who!.name, who!.path, who!.search], ["events", "who did it", "/events/who-did-it", "attacker killer"]);
	assert.deepEqual([list!.path, list!.search], ["/events/list", ""]);
	assert.equal(groups[1]!.topics[0]!.path, "/scripts/eventtimer");
});

test("the page can show all files, every link in them leads somewhere, and the list has room for the names", () => {
	for (const { name, topics } of readContent(resolve(import.meta.dirname, "../content"))) {
		assert.ok(topics.length > 0, name);
		assert.deepEqual(topics.map(topic => topic.name).filter(name => name.length > 24), []);
	}
});

test("text can have code, bold parts and links", () => {
	assert.deepEqual(blocks("Use `on` **every `time`**, see [Paper](https://papermc.io) & more. It's \"it\"."), [{
		type: "text",
		parts: [
			"Use ", { type: "code", text: "on" }, " ", { type: "bold", parts: ["every ", { type: "code", text: "time" }] }, ", see ",
			{ type: "link", to: "https://papermc.io", parts: ["Paper"] }, " & more. It's \"it\".",
		],
	}]);
});

test("links between topics lead to their pages, also from other files", () => {
	const groups = parseContent({
		events: "# events\n\nA.\n\n## listen\n\n[a](#who-did-it) [b](scripts.md#eventtimerjava)\n\n## who did it\n\nB.\n",
		scripts: "# scripts\n\nC.\n\n## EventTimer.java\n\n[c](events.md#listen)\n",
	});
	const links = (block: unknown) => [...JSON.stringify(block).matchAll(/"to":"([^"]+)"/g)].map(match => match[1]);
	assert.deepEqual(links(groups[0]!.topics[0]), ["/events/who-did-it", "/scripts/eventtimer"]);
	assert.deepEqual(links(groups[1]!.topics[0]), ["/events/listen"]);
});

test("a link to a topic that isn't there is an error", () => {
	assert.throws(() => parse("[a](#nothing)"), /events\.md.*#nothing/);
	assert.throws(() => parse("[a](other.md#list)"), /events\.md.*other\.md#list/);
});

test("something the page can't show is an error, so it doesn't get lost", () => {
	assert.throws(() => parse("> A quote"), /events\.md.*blockquote/);
	assert.throws(() => parse("```python\nx\n```"), /events\.md.*python/);
	assert.throws(() => parse("```java wrong\nx\n```\n\nNo output."), /events\.md.*console/);
	assert.throws(() => parse("```skript\nx\n```\n\nNo Java."), /events\.md.*Java/);
});

test("lists, also those that are only names", () => {
	assert.deepEqual(blocks("1. One\n2. `Two` it\n"), [{ type: "list", ordered: true, items: [["One"], [{ type: "code", text: "Two" }, " it"]] }]);
	assert.deepEqual(blocks("- `&0` `<black>`\n- `&1` `<blue>`\n"), [{ type: "names", items: [["&0", "<black>"], ["&1", "<blue>"]] }]);
});

test("tables below each other belong together", () => {
	const one = "| A | B |\n|---|---|\n| `x` | y |\n";
	const table = { head: [["A"], ["B"]], rows: [[[{ type: "code", text: "x" }], ["y"]]] };
	assert.deepEqual(blocks(one), [{ type: "tables", tables: [table] }]);
	assert.deepEqual(blocks(`${one}\n${one}`), [{ type: "tables", tables: [table, table] }]);
});

test("a short example also comes as a whole script", () => {
	const code = "on(X.class, event -> {\n\tlog(event);\n\n\tlog(1);\n});";
	assert.deepEqual(blocks(`\`\`\`java\n${code}\n\`\`\`\n\nAnd:\n\n\`\`\`java\nlog(2);\n\`\`\``), [
		{ type: "example", name: "EventsWhoDidIt.java", part: code, script: wholeScript("EventsWhoDidIt", code) },
		{ type: "text", parts: ["And:"] },
		{ type: "example", name: "EventsWhoDidIt2.java", part: "log(2);", script: wholeScript("EventsWhoDidIt2", "log(2);") },
	]);
	assert.equal(wholeScript("Hi", code), "public class Hi extends Script {\n\t@Override\n\tpublic void load() {\n"
		+ "\t\ton(X.class, event -> {\n\t\t\tlog(event);\n\n\t\t\tlog(1);\n\t\t});\n\t}\n}");
});

test("an example that is a whole script stays like it is", () => {
	const code = "import a.B;\n\npublic class Homes extends Script {\n}";
	assert.deepEqual(blocks(`\`\`\`java\n${code}\n\`\`\``), [{ type: "example", name: "Homes.java", script: code }]);
});

test("a mistake goes with what the console says", () => {
	assert.deepEqual(blocks("```java wrong\nx\n```\n\n```text\nHello.java line 1: no\n    x\n    ^\n```"), [{ type: "mistake", code: "x", says: "Hello.java line 1: no\n    x\n    ^" }]);
});

test("Skript with Java after it is a comparison", () => {
	assert.deepEqual(blocks("```skript\nstop\n```\n```java\nreturn;\n```\n\n```skript\ncancel event\n```\n```java\nevent.setCancelled(true);\n```"), [
		{ type: "comparison", rows: [{ skript: "stop", java: "return;" }, { skript: "cancel event", java: "event.setCancelled(true);" }] },
	]);
});

test("chat and other files", () => {
	assert.deepEqual(blocks("```chat\n<red>Hi\n```"), [{ type: "chat", lines: ["<red>Hi"] }]);
	assert.deepEqual(blocks("```gradle build.gradle\nplugins {}\n```"), [{ type: "file", name: "build.gradle", language: "gradle", text: "plugins {}" }]);
	assert.deepEqual(blocks("```yaml settings/Points.yml\ngoal: 10\n```"), [{ type: "file", name: "settings/Points.yml", language: "yaml", text: "goal: 10" }]);
	assert.deepEqual(blocks("```java shared/Coins.java\nclass Coins {}\n```\n\n```java\nlog(1);\n```"), [
		{ type: "file", name: "shared/Coins.java", language: "java", text: "class Coins {}" },
		{ type: "example", name: "EventsWhoDidIt.java", part: "log(1);", script: wholeScript("EventsWhoDidIt", "log(1);") },
	]);
});
