import { renderToString } from "react-dom/server";
import type { Page } from "../scripts/page.ts";
import { App } from "./app.tsx";
import { describe, titleOf } from "./routes.ts";
import { groups } from "./site.ts";

// scripts/build.ts uses this to write every page as a file, so they're there before any script runs.

export const pages: Page[] = [
	{ path: "/", title: titleOf(undefined), description: "Scripts for your Minecraft server, written in Java. An example for everything script.java can do." },
	...groups.flatMap(group => group.topics.map(topic => ({ path: topic.path, title: titleOf(topic), description: describe(topic, group) }))),
	{ path: "/404", title: "Not found - script.java docs", description: "" },
];

export function render(path: string): string {
	return renderToString(<App path={path} />);
}
