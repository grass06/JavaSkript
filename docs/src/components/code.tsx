import { Fragment, type ReactElement, type ReactNode, useEffect, useState } from "react";
import { highlight, type Language, type Piece } from "../highlight.ts";
import { Button } from "../ui/button.tsx";
import { ScrollArea } from "../ui/scroll-area.tsx";
import { toast } from "../ui/toast.tsx";
import { Tip } from "../ui/tooltip.tsx";
import { ChangingIcon, Icon } from "./icon.tsx";

export function Highlighted({ code, language }: { code: string; language: Language }): ReactElement {
	return <Pieces pieces={highlight(code, language)} />;
}

export function Pieces({ pieces }: { pieces: Piece[] }): ReactElement {
	return <>{pieces.map(({ kind, text }, index) => (kind ? <span className={kind} key={index}>{text}</span> : <Fragment key={index}>{text}</Fragment>))}</>;
}

/** Code with its name above it, and buttons to get it. */
export function CodeBox({ title, copy, save, children }: { title: ReactNode; copy?: string; save?: string; children: ReactNode }): ReactElement {
	return (
		<figure className="my-4 border">
			<figcaption className="flex h-9.5 items-center border-b bg-panel text-muted">
				{typeof title === "string" ? <span className="truncate px-3">{title}</span> : <ScrollArea className="min-w-0">{title}</ScrollArea>}
				{copy !== undefined && (
					<span className="ml-auto flex shrink-0 gap-0.5 px-0.5" data-script>
						{save && <SaveButton name={save} text={copy} />}
						<CopyButton text={copy} />
					</span>
				)}
			</figcaption>
			{children}
		</figure>
	);
}

/** A block of code that you can scroll sideways when it's too wide. */
export function CodeBlock({ children }: { children: ReactNode }): ReactElement {
	return (
		<ScrollArea>
			<pre className="w-fit px-3 py-3 leading-6 [tab-size:4]"><code>{children}</code></pre>
		</ScrollArea>
	);
}

function CopyButton({ text }: { text: string }): ReactElement {
	const [copies, setCopies] = useState(0);
	useEffect(() => {
		if (copies === 0) return;
		const timer = setTimeout(() => setCopies(0), 1500);
		return () => clearTimeout(timer);
	}, [copies]);

	async function copy(button: Element) {
		try {
			await navigator.clipboard.writeText(text);
			setCopies(copies => copies + 1);
			toast("Copied!", button);
		} catch {
			toast("Your browser doesn't allow that", button);
		}
	}
	return (
		<Tip aria-label="Copy" onClick={event => copy(event.currentTarget)} render={<Button size="icon" variant="ghost" />} text="Copy">
			<ChangingIcon changed={copies > 0} from="copy" to="check" />
		</Tip>
	);
}

function SaveButton({ name, text }: { name: string; text: string }): ReactElement {
	function save() {
		const link = document.createElement("a");
		link.href = `data:text/plain;charset=utf-8,${encodeURIComponent(text)}`;
		link.download = name;
		link.click();
	}
	return (
		<Tip aria-label={`Download ${name}`} onClick={save} render={<Button size="icon" variant="ghost" />} text={`Download ${name}`}>
			<Icon name="download" />
		</Tip>
	);
}
