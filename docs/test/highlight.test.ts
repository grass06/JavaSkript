import assert from "node:assert/strict";
import { test } from "node:test";
import { highlight, type Language } from "../src/highlight.ts";

/** The colored pieces, like "keyword:public". */
const colors = (code: string, language: Language) => highlight(code, language).filter(piece => piece.kind).map(piece => `${piece.kind}:${piece.text}`);

test("nothing gets lost", () => {
	const code = "// hi\npublic class A extends Script {\n\tchar c = '\\'';\n\tString s = \"<red>\\\"\" + 1_000L;\n}\n";
	assert.equal(highlight(code, "java").map(piece => piece.text).join(""), code);
});

test("Java", () => {
	assert.deepEqual(colors("@Override\npublic void load() {", "java"), ["annotation:@Override", "keyword:public", "keyword:void", "function:load"]);
	assert.deepEqual(colors("int max = MAX_SIZE * 1.5f; // why", "java"), ["keyword:int", "constant:MAX_SIZE", "number:1.5f", "comment:// why"]);
	assert.deepEqual(colors("players.map(Player::getName)", "java"), ["function:map", "type:Player", "function:getName"]);
});

test("script.java's own methods stand out, but not others with the same name", () => {
	assert.deepEqual(colors("send(player, vars.get(x))", "java"), ["own:send", "own:vars", "function:get"]);
	assert.deepEqual(colors("list.every(x); world.x", "java"), ["function:every"]);
	assert.deepEqual(colors("player.send(1)", "java"), ["function:send", "number:1"]);
});

test("tags in text have their own color", () => {
	assert.deepEqual(colors('"<gold>Hi "', "java"), ['string:"', "tag:<gold>", 'string:Hi "']);
	assert.deepEqual(colors('"<hover:show_text:\'<red>Boo!\'>It\'s <b>"', "java"), ['string:"', "tag:<hover:show_text:'<red>Boo!'>", "string:It's ", "tag:<b>", 'string:"']);
	assert.deepEqual(colors('send "&aHi"', "skript"), ["effect:send", 'string:"', "tag:&a", 'string:Hi"']);
});

test("Skript", () => {
	assert.deepEqual(colors("on join:\n\tloop {warps::*}:\n\t\tset {_x} to 10%", "skript"), [
		"structure:on", "keyword:loop", "variable:{warps::*}", "effect:set", "variable:{_x}", "number:10%",
	]);
});
