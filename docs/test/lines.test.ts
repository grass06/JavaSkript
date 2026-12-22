import assert from "node:assert/strict";
import { test } from "node:test";
import { wholeScript } from "../src/content.ts";
import { consoleLines, exampleLines } from "../src/lines.ts";

const text = (lines: { text: string }[][]) => lines.map(pieces => pieces.map(piece => piece.text).join("")).join("\n");

test("a short example is between the lines that the whole script has around it", () => {
	const part = "on(X.class, event -> {\n\tlog(1);\n\n\t/* a\n\t   b */\n});";
	const { before, lines, after } = exampleLines({ type: "example", name: "A.java", part, script: wholeScript("A", part) });
	assert.equal(text(before), "public class A extends Script {\n\t@Override\n\tpublic void load() {");
	assert.equal(text(lines), part);
	assert.equal(text(after), "\t}\n}");
});

test("a whole script has nothing around it, and colors go over line ends", () => {
	const script = "/* a\n   b */\n\npublic class A extends Script {\n}";
	const { before, lines, after } = exampleLines({ type: "example", name: "A.java", script });
	assert.deepEqual([before, after], [[], []]);
	assert.equal(text(lines), script);
	assert.deepEqual(lines.slice(1, 3), [[{ kind: "comment", text: "   b */" }], []]);
});

test("the ^ of the console goes below its letter, also when the letters aren't equally wide", () => {
	assert.deepEqual(consoleLines("Hello.java line 5: ';' expected\n    send(player)\n               ^\nend"), [
		{ below: "", text: "Hello.java line 5: ';' expected" }, { below: "", text: "    send(player)" }, { below: "    send(player", text: "^" }, { below: "", text: "end" },
	]);
	// Here it's behind the line
	assert.deepEqual(consoleLines("  hi()\n      ^").at(-1), { below: "  hi()", text: "^" });
	assert.deepEqual(consoleLines("  hi()\n         ^").at(-1), { below: "  hi()   ", text: "^" });
});
