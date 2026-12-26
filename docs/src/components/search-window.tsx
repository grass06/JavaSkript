import { type ReactElement, type RefObject, useMemo, useRef, useState } from "react";
import { Link } from "../router.tsx";
import { mark, type Result } from "../search.ts";
import { search } from "../site.ts";
import { Command, CommandDialog, CommandDialogPopup, CommandEmpty, CommandFooter, CommandInput, CommandItem, CommandList } from "../ui/command.tsx";
import { Kbd } from "../ui/kbd.tsx";
import { Icon } from "./icon.tsx";

export function SearchWindow({ open, setOpen, page }: { open: boolean; setOpen: (open: boolean) => void; page: RefObject<HTMLElement | null> }): ReactElement {
	const picked = useRef(false);

	function change(open: boolean, pick = false) {
		picked.current = pick;
		setOpen(open);
	}

	/** After you chose something, the keyboard goes on in that page. */
	function closed() {
		if (picked.current) page.current?.focus({ preventScroll: true });
	}
	return (
		<CommandDialog onOpenChange={open => change(open)} onOpenChangeComplete={open => open || closed()} open={open}>
			<CommandDialogPopup aria-label="Search" finalFocus={() => !picked.current}>
				<Search onPick={() => change(false, true)} />
			</CommandDialogPopup>
		</CommandDialog>
	);
}

function Search({ onPick }: { onPick: () => void }): ReactElement {
	const [query, setQuery] = useState("");
	const results = useMemo(() => search(query), [query]);
	return (
		<Command items={results} itemToStringValue={result => result.topic.path} mode="none" onValueChange={setQuery} value={query}>
			<CommandInput aria-label="Search" placeholder="Search" />
			<CommandEmpty><p className="border-t px-3.5 py-6 text-muted">Nothing found.</p></CommandEmpty>
			<CommandList className="not-empty:border-t">
				{(result: Result) => (
					<CommandItem key={result.topic.path} onClick={onPick} render={<Link to={result.topic.path} />} value={result}>
						<span className="truncate text-white sm:w-96 sm:shrink-0"><span className="text-faint"><Marked query={query} text={`${result.topic.group}/`} /></span><Marked query={query} text={result.topic.name} /></span>
						<span className="truncate text-faint max-sm:hidden"><Marked query={query} text={result.line} /></span>
					</CommandItem>
				)}
			</CommandList>
			<CommandFooter className="max-sm:hidden pointer-coarse:hidden">
				<span className="flex items-center gap-1.5"><Kbd><Icon name="up" /></Kbd><Kbd><Icon name="down" /></Kbd>choose</span>
				<span className="flex items-center gap-1.5"><Kbd>Enter</Kbd>open</span>
				<span className="flex items-center gap-1.5"><Kbd>Esc</Kbd>close</span>
			</CommandFooter>
		</Command>
	);
}

/** Text with the words that you looked for in green. */
function Marked({ text, query }: { text: string; query: string }): ReactElement[] {
	return mark(text, query).map((part, index) => <span className={part.found ? "text-accent" : undefined} key={index}>{part.text}</span>);
}
