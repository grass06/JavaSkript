import assert from "node:assert/strict";
import { test } from "node:test";
import { parseMessage, styleOfTag } from "../src/minimessage.ts";

/** Each letter's color, for comparing with what the real MiniMessage gives. */
const colors = (message: string) => parseMessage(message).flatMap(part => [...part.text].map(() => part.color?.slice(1)));

test("names and codes of colors", () => {
	assert.deepEqual(parseMessage("Hi <gold>you<#4dcda4>!"), [{ text: "Hi " }, { text: "you", color: "#FFAA00" }, { text: "!", color: "#4DCDA4" }]);
});

test("a tag counts until it's closed", () => {
	assert.deepEqual(parseMessage("<green>a<bold>b</bold>c</green>d"), [
		{ text: "a", color: "#55FF55" }, { text: "b", color: "#55FF55", bold: true }, { text: "c", color: "#55FF55" }, { text: "d" },
	]);
	assert.deepEqual(parseMessage("<gray>It was <strikethrough>100</strikethrough>, <gold>50"), [
		{ text: "It was ", color: "#AAAAAA" }, { text: "100", color: "#AAAAAA", struck: true }, { text: ", ", color: "#AAAAAA" }, { text: "50", color: "#FFAA00" },
	]);
});

test("closing a tag closes the ones inside it too", () => {
	assert.deepEqual(parseMessage("<red>a<bold>b</red>c"), [{ text: "a", color: "#FF5555" }, { text: "b", color: "#FF5555", bold: true }, { text: "c" }]);
});

test("a gradient is like the real one", () => {
	assert.deepEqual(colors("<gradient:#4DCDA4:#7AA2F7>From one color to another</gradient>"), `4DCDA4 4FCBA7 51C9AB 53C8AE 55C6B2 56C4B5 58C2B9 5AC0BC
		5CBFC0 5EBDC3 60BBC7 62B9CA 64B8CE 65B6D1 67B4D4 69B2D8 6BB0DB 6DAFDF 6FADE2 71ABE6 73A9E9 74A7ED 76A6F0 78A4F4 7AA2F7`.split(/\s+/));
});

test("a rainbow is like the real one", () => {
	assert.deepEqual(colors("<rainbow>All of them</rainbow>"), "FF0000 FF8B00 E7FF00 5CFF00 00FF2E 00FFB9 00B9FF 002EFF 5C00FF E700FF FF008B".split(" "));
});

test("clicks and hints, with quotes around them", () => {
	assert.deepEqual(parseMessage("<aqua><click:run_command:'/kit'><hover:show_text:'<red>Once a day'>[Get a kit]"), [
		{ text: "[Get a kit]", color: "#55FFFF", click: { action: "run_command", value: "/kit" }, hint: "<red>Once a day" },
	]);
	assert.deepEqual(parseMessage("<click:open_url:'https://papermc.io'>x</click>y"), [{ text: "x", click: { action: "open_url", value: "https://papermc.io" } }, { text: "y" }]);
});

test("an unknown tag is just text, like in the game", () => {
	assert.deepEqual(parseMessage("Use /hug <player>."), [{ text: "Use /hug <player>." }]);
});

test("a tag by itself can look like what it does", () => {
	assert.deepEqual(styleOfTag("<gold>"), { color: "#FFAA00" });
	assert.deepEqual(styleOfTag("<bold>"), { bold: true });
	for (const text of ["<reset>", "gold", "<gold>Hi", "<constructor>", "<key:key.jump>", "<gradient:#000000:#FFFFFF>"]) assert.equal(styleOfTag(text), undefined, text);
});
