import { createRoot, hydrateRoot } from "react-dom/client";
import { App } from "./app.tsx";
import { addressOf } from "./router.tsx";
import { pathIn } from "./routes.ts";
import { forward, topicAt } from "./site.ts";
import "./style.css";

const root = document.getElementById("root")!;
const path = pathIn(location.pathname, import.meta.env.BASE_URL);
const exists = (path: string) => path === "/" || topicAt(path) !== undefined;
const better = forward(path);

if (root.dataset.path === path || (root.dataset.path === "/404" && !exists(better))) {
	hydrateRoot(root, <App path={path} />);
} else if (exists(better) && location.pathname !== addressOf(better)) {
	// The address isn't quite right, for example because of a capital letter
	location.replace(addressOf(better) + location.search + location.hash);
} else {
	createRoot(root).render(<App path={path} />);
}
