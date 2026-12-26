import { type ReactElement, useEffect, useRef, useState } from "react";
import { Header } from "./components/header.tsx";
import { Hints } from "./components/message.tsx";
import { Footer, HomePage, NotFoundPage, TopicPage } from "./components/pages.tsx";
import { SearchWindow } from "./components/search-window.tsx";
import { Previews } from "./components/text.tsx";
import { TopicList } from "./components/topic-list.tsx";
import { Router, useRouter } from "./router.tsx";
import { titleOf } from "./routes.ts";
import { topicAt } from "./site.ts";
import { ToastProvider } from "./ui/toast.tsx";
import { TooltipProvider, Tooltips } from "./ui/tooltip.tsx";

export function App({ path }: { path: string }): ReactElement {
	return (
		<Router path={path}>
			<TooltipProvider delay={400}>
				<ToastProvider>
					<Site />
				</ToastProvider>
			</TooltipProvider>
		</Router>
	);
}

function Site(): ReactElement {
	const { path, moved } = useRouter();
	const [searching, setSearching] = useState(false);
	const main = useRef<HTMLElement>(null);
	const topic = topicAt(path);
	const title = topic || path === "/" ? titleOf(topic) : "Not found - script.java docs";
	const search = () => setSearching(true);

	useEffect(() => {
		const press = (event: KeyboardEvent) => {
			const writing = event.target instanceof HTMLInputElement;
			if ((event.key === "/" && !writing && !event.altKey) || (event.key.toLowerCase() === "k" && (event.ctrlKey || event.metaKey))) {
				event.preventDefault();
				setSearching(true);
			}
		};
		addEventListener("keydown", press);
		return () => removeEventListener("keydown", press);
	}, []);

	useEffect(() => {
		document.title = title;
		// When what you clicked on is gone, the keyboard goes on from the start of the page
		if (moved && document.activeElement === document.body) main.current?.focus({ preventScroll: true });
	}, [title, moved]);

	return (
		<>
			<a className="fixed top-0 left-0 z-60 -translate-y-full border bg-panel px-3 py-1 text-white focus:translate-y-0" href="#content">Skip the list</a>
			<div className="middle-[1404px] min-[1404px]:border-x">
				<Header onSearch={search} topic={topic} />
				<div className="lg:grid lg:grid-cols-[348px_minmax(0,1fr)]">
					<aside className="sticky top-11 h-[calc(100dvh-44px)] border-r max-lg:hidden" data-list>
						<TopicList onSearch={search} topic={topic} />
					</aside>
					<main className="min-w-0 p-7 outline-none max-lg:px-3.5" id="content" ref={main} tabIndex={-1}>
						<div key={path}>{topic ? <TopicPage moved={moved} topic={topic} /> : path === "/" ? <HomePage /> : <NotFoundPage onSearch={search} />}</div>
						<Footer topic={topic} />
					</main>
				</div>
			</div>
			<p aria-live="assertive" className="sr-only">{moved && title}</p>
			<SearchWindow open={searching} page={main} setOpen={setSearching} />
			<Tooltips />
			<Hints />
			<Previews />
		</>
	);
}
