import { appendFileSync, mkdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { pathToFileURL } from "node:url";
import { build } from "vite";
import { fill, type Page } from "./page.ts";

// Makes the site in docs/dist, with a file for every page.

const docs = resolve(import.meta.dirname, ".."), dist = resolve(docs, "dist"), server = resolve(docs, "node_modules/.prerender");
process.env.NODE_ENV = "production";
process.chdir(docs);

await build();
await build({ logLevel: "warn", build: { ssr: "src/prerender.tsx", outDir: server, emptyOutDir: true, copyPublicDir: false, license: false } });

const { pages, render }: { pages: Page[]; render: (path: string) => string } = await import(pathToFileURL(resolve(server, "prerender.js")).href);
const template = readFileSync(resolve(dist, "index.html"), "utf8");
for (const page of pages) {
	const file = resolve(dist, `${page.path === "/" ? "index" : page.path.slice(1)}.html`);
	mkdirSync(dirname(file), { recursive: true });
	writeFileSync(file, fill(template, page, render(page.path)));
}
rmSync(server, { recursive: true });

// Vite knows the licenses of the packages, but not of what's copied from coss ui
appendFileSync(resolve(dist, "licenses.txt"), `\n## coss ui\n\n${readFileSync(resolve(docs, "src/ui/LICENSE"), "utf8")}`);
console.log(`${pages.length} pages in docs/dist`);
