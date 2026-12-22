/** Everything in the folder "content". vite.config.ts makes it. */
declare module "virtual:content" {
	const groups: import("./content.ts").Group[];
	export default groups;
}
