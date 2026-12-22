// The icons. Every # is a pixel, and those are as big as the ones of the font.

export type IconName = keyof typeof DRAWINGS;

export const DRAWINGS = {
	search: [
		".###...",
		"#...#..",
		"#...#..",
		"#...#..",
		".###...",
		"....#..",
		".....#.",
		"......#",
	],
	menu: [
		"#######",
		".......",
		".......",
		"#######",
		".......",
		".......",
		"#######",
	],
	close: [
		"#.....#",
		".#...#.",
		"..#.#..",
		"...#...",
		"..#.#..",
		".#...#.",
		"#.....#",
	],
	copy: [
		"..######",
		"..#....#",
		"######.#",
		"#....#.#",
		"#....#.#",
		"#....###",
		"#....#..",
		"######..",
	],
	check: [
		"........",
		".......#",
		"......#.",
		".....#..",
		"#...#...",
		".#.#....",
		"..#.....",
		"........",
	],
	download: [
		"...##...",
		"...##...",
		"...##...",
		".######.",
		"..####..",
		"...##...",
		"........",
		"########",
	],
	chevron: [
		"..#....",
		"...#...",
		"....#..",
		".....#.",
		"....#..",
		"...#...",
		"..#....",
	],
	left: [
		"...#...",
		"..#....",
		".#.....",
		"#######",
		".#.....",
		"..#....",
		"...#...",
	],
	right: [
		"...#...",
		"....#..",
		".....#.",
		"#######",
		".....#.",
		"....#..",
		"...#...",
	],
	up: [
		"..#..",
		".###.",
		"#.#.#",
		"..#..",
		"..#..",
		"..#..",
	],
	down: [
		"..#..",
		"..#..",
		"..#..",
		"#.#.#",
		".###.",
		"..#..",
	],
} satisfies Record<string, string[]>;

/** An SVG path with a rectangle for every row of pixels that touch. */
export function pathOf(rows: string[]): string {
	return rows.flatMap((row, y) => [...row.matchAll(/#+/g)].map(({ index, 0: { length } }) => `M${index} ${y}h${length}v1h-${length}z`)).join("");
}

/** Where the pixels of a drawing are, one by one. */
export function pixelsOf(rows: string[]): { x: number; y: number }[] {
	return rows.flatMap((row, y) => [...row.matchAll(/#/g)].map(({ index }) => ({ x: index, y })));
}
