import assert from "node:assert/strict";
import { test } from "node:test";
import { DRAWINGS, pathOf } from "../src/pixels.ts";

test("a drawing becomes one shape for each row of pixels", () => {
	assert.equal(pathOf(["#..#", "....", ".##."]), "M0 0h1v1h-1zM3 0h1v1h-1zM1 2h2v1h-2z");
});

test("every row of a drawing is equally long", () => {
	for (const [name, rows] of Object.entries(DRAWINGS)) assert.deepEqual([...new Set(rows.map(row => row.length))].length, 1, name);
});
