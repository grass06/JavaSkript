import type { ReactElement } from "react";
import type { Block, Table, Text } from "../content.ts";
import { consoleLines } from "../lines.ts";
import { plain } from "../search.ts";
import { Accordion, AccordionItem, AccordionPanel, AccordionTrigger } from "../ui/accordion.tsx";
import { cn } from "../ui/cn.ts";
import { CodeBlock, CodeBox, Highlighted } from "./code.tsx";
import { ExampleBox } from "./example.tsx";
import { doesSomething, Message } from "./message.tsx";
import { Code, RichText } from "./text.tsx";

/** Everything that a topic has. When you come from another page, it moves in from top to bottom. */
export function Blocks({ blocks, moved }: { blocks: Block[]; moved: boolean }): ReactElement[] {
	return blocks.map((block, index) => (
		<div className={cn(moved && "animate-rise")} key={index} style={moved ? { animationDelay: `${Math.min(index + 1, 6) * 50}ms` } : undefined}>
			<BlockView block={block} />
		</div>
	));
}

function BlockView({ block }: { block: Block }): ReactElement {
	switch (block.type) {
		case "text": return <p className="my-3 max-w-220 wrap-break-word"><RichText parts={block.parts} /></p>;
		case "list": return <List items={block.items} ordered={block.ordered} />;
		case "names": return <Names items={block.items} />;
		case "tables": return block.tables.length > 1 ? <Tables tables={block.tables} /> : <OneTable table={block.tables[0]!} />;
		case "example": return <ExampleBox example={block} />;
		case "mistake": return <Mistake code={block.code} says={block.says} />;
		case "comparison": return <Comparison rows={block.rows} />;
		case "chat": return <Chat lines={block.lines} />;
		case "file": return <CodeBox copy={`${block.text}\n`} save={block.name.replace(/.*\//, "")} title={block.name}><CodeBlock><Highlighted code={block.text} language={block.language} /></CodeBlock></CodeBox>;
	}
}

function List({ ordered, items }: { ordered: boolean; items: Text[][] }): ReactElement {
	const Tag = ordered ? "ol" : "ul";
	return (
		<Tag className={cn("my-3 max-w-220 pl-7 marker:text-muted", ordered ? "list-decimal" : "list-disc")}>
			{items.map((item, index) => <li className="wrap-break-word" key={index}><RichText parts={item} /></li>)}
		</Tag>
	);
}

/** Lots of short names, like the packages that are imported. */
function Names({ items }: { items: string[][] }): ReactElement {
	const pairs = items[0]!.length > 1;
	return (
		<ul className={cn("my-4 grid gap-x-6 border px-3 py-2", pairs ? "grid-cols-[repeat(auto-fill,220px)] bg-hover" : "grid-cols-[repeat(auto-fill,min(420px,100%))]")}>
			{items.map(names => (
				<li className="flex" key={names.join()}>
					{names.map((name, index) => <Code className={cn("bg-transparent p-0 wrap-anywhere", pairs ? index === 0 && "w-9 text-muted" : "text-normal")} key={name} text={name} />)}
				</li>
			))}
		</ul>
	);
}

function OneTable({ table: { head, rows } }: { table: Table }): ReactElement {
	return (
		<div className="@container my-4 border">
			<table className="w-full @max-[840px]:block">
				<thead className="@max-[840px]:hidden">
					<tr className="border-b bg-panel">{head.map((cell, index) => <th className="px-3 py-1 text-left font-normal text-muted" key={index}><RichText parts={cell} /></th>)}</tr>
				</thead>
				<Rows first="@min-[840px]:w-1 @min-[840px]:pr-6 [&>div]:@min-[840px]:w-max [&>div]:@min-[840px]:max-w-[round(down,55cqw,1px)]" rows={rows} lines />
			</table>
		</div>
	);
}

/** Tables that belong together. You can close the ones you don't need. */
function Tables({ tables }: { tables: Table[] }): ReactElement {
	const names = tables.map(table => plain(table.head[0]!));
	return (
		<div className="@container my-4">
			<Accordion defaultValue={names}>
				{tables.map((table, index) => (
					<AccordionItem key={index} value={names[index]}>
						<AccordionTrigger>{names[index]}</AccordionTrigger>
						<AccordionPanel>
							<table className="my-1 w-full @max-[840px]:block"><Rows first="@min-[840px]:w-90" rows={table.rows} /></table>
						</AccordionPanel>
					</AccordionItem>
				))}
			</Accordion>
		</div>
	);
}

/** Without enough room for columns, like on a phone, the cells of a row are below each other. */
function Rows({ rows, first, lines }: { rows: Text[][][]; first: string; lines?: boolean }): ReactElement {
	return (
		<tbody className="@max-[840px]:block">
			{rows.map((row, index) => (
				<tr className={cn("transition-colors duration-100 hover:bg-panel @max-[840px]:block @max-[840px]:py-1", lines && "not-first:border-t")} key={index}>
					{row.map((cell, index) => <td className={cn("px-3 align-top wrap-break-word @max-[840px]:block", lines && "@min-[840px]:py-1", index === 0 && first, index === 0 && "[&>div>code]:bg-transparent [&>div>code]:p-0")} key={index}><div><RichText parts={cell} /></div></td>)}
				</tr>
			))}
		</tbody>
	);
}

/** Code that doesn't work, with what the console says about it. */
function Mistake({ code, says }: { code: string; says: string }): ReactElement {
	return (
		<CodeBox title={<span className="px-3 text-error">wrong</span>}>
			<CodeBlock><Highlighted code={code} language="java" /></CodeBlock>
			<p className="border-y bg-panel px-3 py-0.5 text-muted">in the console</p>
			<pre className="px-3 py-3 leading-6 wrap-anywhere whitespace-pre-wrap text-error">
				{consoleLines(says).map(({ below, text }, index) => <span className="block" key={index}>{below && <span className="invisible">{below}</span>}{text}</span>)}
			</pre>
		</CodeBox>
	);
}

/** Skript on the left, Java on the right. On a phone they're below each other. */
function Comparison({ rows }: { rows: { skript: string; java: string }[] }): ReactElement {
	const cell = "px-3 py-1.5 leading-6 wrap-anywhere whitespace-pre-wrap [tab-size:4]";
	return (
		<div className="my-4 border [--columns:round(40%,1px)_minmax(0,1fr)]">
			<div className="grid-cols-(--columns) border-b bg-panel text-muted max-sm:hidden sm:grid">
				<span className="px-3 py-1">Skript</span>
				<span className="border-l px-3 py-1">Java</span>
			</div>
			{rows.map(({ skript, java }, index) => (
				<div className="grid-cols-(--columns) transition-colors duration-100 not-last:border-b hover:bg-panel sm:grid" key={index}>
					<pre className={cn(cell, "max-sm:border-b max-sm:border-dashed")}><code><Highlighted code={skript} language="skript" /></code></pre>
					<pre className={cn(cell, "sm:border-l")}><code><Highlighted code={java} language="java" /></code></pre>
				</div>
			))}
		</div>
	);
}

function Chat({ lines }: { lines: string[] }): ReactElement {
	return (
		<CodeBox title={lines.some(doesSomething) ? "what players see - try it" : "what players see"}>
			<div className="px-3 py-2">{lines.map((line, index) => <p className="wrap-anywhere" key={index}><Message text={line} /></p>)}</div>
		</CodeBox>
	);
}
