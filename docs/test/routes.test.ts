import assert from "node:assert/strict";
import { test } from "node:test";
import { parseContent } from "../src/content.ts";
import { describe, pathIn, titleOf } from "../src/routes.ts";

test("a page has the same path, however its address is written", () => {
	const path = (address: string) => pathIn(address, "/script.java/");
	for (const address of ["/script.java/", "/script.java", "/script.java/index.html", "/script.java//"]) assert.equal(path(address), "/", address);
	for (const address of ["/script.java/scripts/homes", "/script.java/scripts/homes/", "/script.java/scripts/homes.html", "/script.java/Scripts/Homes.java"]) assert.equal(path(address), "/scripts/homes", address);
	assert.equal(path("/script.java/%E0%A4%A"), "/%e0%a4%a");
});

test("titles and descriptions of pages", () => {
	const [group] = parseContent({ events: `# events\n\nWhen something happens.\n\n## cancel\n\n\`\`\`java\nx();\n\`\`\`\n\n**Cancel** \`it\`.\n\n## list\n\n\`\`\`java\ny();\n\`\`\`\n\n## long\n\n${"word ".repeat(50)}\n` });
	const [cancel, list, long] = group!.topics;
	assert.equal(titleOf(undefined), "script.java docs");
	assert.equal(titleOf(cancel), "events/cancel - script.java docs");
	assert.equal(describe(cancel!, group!), "Cancel it.");
	assert.equal(describe(list!, group!), "When something happens.");
	assert.match(describe(long!, group!), /^(word )+word\.\.\.$/);
	assert.ok(describe(long!, group!).length <= 160);
});
