import { readdirSync } from "node:fs";
import { resolve } from "node:path";
import tailwindcss from "@tailwindcss/vite";
import react from "@vitejs/plugin-react";
import { defineConfig, type Plugin } from "vite";
import { readContent } from "./src/content.ts";

export default defineConfig({
	base: "/script.java/",
	plugins: [react(), tailwindcss(), content()],
	build: { chunkSizeWarningLimit: 1000, license: { fileName: "licenses.txt" } },
});

/** Makes the files in content available as "virtual:content", already parsed. */
function content(): Plugin {
	const name = "virtual:content", folder = resolve(import.meta.dirname, "content");
	return {
		name: "content",
		resolveId: id => (id === name ? `\0${name}` : undefined),
		load(id) {
			if (id !== `\0${name}`) return undefined;
			for (const file of readdirSync(folder)) this.addWatchFile(resolve(folder, file));
			return `export default JSON.parse(${JSON.stringify(JSON.stringify(readContent(folder)))})`;
		},
	};
}
