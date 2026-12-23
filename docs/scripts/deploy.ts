import { execFileSync } from "node:child_process";
import { rmSync } from "node:fs";
import { resolve } from "node:path";

// Puts docs/dist on the branch gh-pages. GitHub shows that at https://grass06.github.io/script.java/.
// The branch has only one commit, because everything in it can be built again.

const docs = resolve(import.meta.dirname, ".."), index = resolve(docs, "node_modules/.deploy-index");

/** Has its own list of files, so what you have staged stays like it is. */
function git(...args: string[]): string {
	return execFileSync("git", ["--work-tree=.", "-c", "core.autocrlf=false", ...args], {
		cwd: resolve(docs, "dist"),
		env: { ...process.env, GIT_INDEX_FILE: index },
		encoding: "utf8",
		stdio: ["ignore", "pipe", "inherit"],
	}).trim();
}

rmSync(index, { force: true });
git("add", "--all", "--force", ".");
const commit = git("commit-tree", git("write-tree"), "-m", `Docs of ${git("rev-parse", "--short", "HEAD")}`);
git("push", "--force", "origin", `${commit}:refs/heads/gh-pages`);
rmSync(index);
console.log("Published. It takes about a minute until you see it at https://grass06.github.io/script.java/.");
