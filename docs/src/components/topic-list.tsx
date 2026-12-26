import { type ReactElement, useEffect, useRef, useState } from "react";
import type { Topic } from "../content.ts";
import { markedRow } from "../list.ts";
import { Link } from "../router.tsx";
import { examples, groups } from "../site.ts";
import { cn } from "../ui/cn.ts";
import { Collapsible, CollapsiblePanel, CollapsibleTrigger } from "../ui/collapsible.tsx";
import { Kbd } from "../ui/kbd.tsx";
import { ScrollArea } from "../ui/scroll-area.tsx";
import { Icon } from "./icon.tsx";

const ROW = 28;

/** The list on the left. The group you're in is open, and so are the ones that you open yourself. */
export function TopicList({ topic, onSearch, onPick }: { topic: Topic | undefined; onSearch: () => void; onPick?: () => void }): ReactElement {
	const [chosen, setChosen] = useState<Record<string, boolean>>({});
	const [shown, setShown] = useState(topic);
	const viewport = useRef<HTMLDivElement>(null);
	const current = topic?.group ?? "start";
	const isOpen = (group: string) => chosen[group] ?? group === current;
	const row = topic && markedRow(groups, isOpen, topic);

	if (topic !== shown) {
		setShown(topic);
		if (topic && !isOpen(topic.group)) setChosen({ ...chosen, [topic.group]: true });
	}

	useEffect(() => {
		const follow = () => {
			const list = viewport.current;
			if (!list || row === undefined) return;
			const top = row * ROW;
			if (top < list.scrollTop || top + ROW > list.scrollTop + list.clientHeight) list.scrollTo({ top: top - list.clientHeight / 2, behavior: "smooth" });
		};
		// Once the groups have opened and closed
		const timer = setTimeout(follow, 220);
		return () => clearTimeout(timer);
	}, [topic]);

	return (
		<nav aria-label="Examples" className="flex h-full flex-col">
			<button className="m-1.5 flex h-9 shrink-0 items-center gap-2 border border-accent-dark bg-panel px-2 text-muted transition-colors hover:border-accent hover:text-white" data-script onClick={onSearch} type="button">
				<Icon name="search" />
				Search
				<Kbd className="-mr-1 ml-auto max-lg:hidden">/</Kbd>
			</button>
			<ScrollArea className="flex flex-1 flex-col" viewport={viewport}>
				<div className="relative py-0.5">
					{row !== undefined && <div className="absolute inset-x-0 h-7 border-l-4 border-accent bg-selected transition-[translate] duration-200 ease-in-out" data-script style={{ translate: `0 ${row * ROW}px` }} />}
					{groups.map(group => (
						<Collapsible key={group.name} onOpenChange={open => setChosen({ ...chosen, [group.name]: open })} open={isOpen(group.name)}>
							<CollapsibleTrigger className={cn("group/trigger relative flex h-7 w-full items-center gap-2 pr-3.5 pl-3 text-muted transition-colors duration-100 hover:text-white focus-visible:-outline-offset-2", group.name === topic?.group && "text-white")}>
								<Icon className="text-faint transition-transform duration-200 ease-in-out group-data-panel-open/trigger:rotate-90" name="chevron" />
								{group.name}
								<span className="ml-auto text-faint">{group.topics.length}</span>
							</CollapsibleTrigger>
							<CollapsiblePanel>
								<ul>
									{group.topics.map(topic => (
										<li key={topic.path}>
											<Link
												aria-current={row !== undefined && topic === shown ? "page" : undefined}
												className="relative block h-7 truncate pr-3.5 pl-11 text-white max-lg:pr-1 transition-colors duration-100 not-aria-[current]:hover:bg-panel focus-visible:-outline-offset-2"
												onClick={onPick}
												to={topic.path}
											>
												{topic.name}
											</Link>
										</li>
									))}
								</ul>
							</CollapsiblePanel>
						</Collapsible>
					))}
				</div>
			</ScrollArea>
			<p className="shrink-0 px-3.5 py-1.5 text-muted">{examples} examples - all tested</p>
		</nav>
	);
}
