import { Fragment, type ReactElement, useMemo, useRef } from "react";
import type { Example } from "../content.ts";
import type { Piece } from "../highlight.ts";
import { exampleLines } from "../lines.ts";
import { cn } from "../ui/cn.ts";
import { Tabs, TabsList, TabsPanel, TabsTab } from "../ui/tabs.tsx";
import { useWhole } from "../whole.ts";
import { CodeBlock, CodeBox, Pieces } from "./code.tsx";

export function ExampleBox({ example }: { example: Example }): ReactElement {
	return example.part === undefined ? <WholeExample example={example} /> : <ShortExample example={example} part={example.part} />;
}

function WholeExample({ example }: { example: Example }): ReactElement {
	const { lines } = useMemo(() => exampleLines(example), [example]);
	return (
		<CodeBox copy={`${example.script}\n`} save={example.name} title={example.name}>
			<CodeBlock><Lines lines={lines} /></CodeBlock>
		</CodeBox>
	);
}

/** An example that goes in load(). You can also see it as a whole script: then the lines around it show up. */
function ShortExample({ example, part }: { example: Example; part: string }): ReactElement {
	const { before, lines, after } = useMemo(() => exampleLines(example), [example]);
	const [whole, setWhole] = useWhole();
	const box = useRef<HTMLDivElement>(null);
	const value = whole ? "whole" : "part";

	function change(value: string) {
		hold(box.current!);
		setWhole(value === "whole");
	}
	return (
		<Tabs onValueChange={change} ref={box} value={value}>
			<CodeBox
				copy={`${whole ? example.script : part}\n`}
				save={whole ? example.name : undefined}
				title={(
					<TabsList aria-label="How much of the script to show">
						<TabsTab value="part">in load()</TabsTab>
						<TabsTab value="whole">whole script</TabsTab>
					</TabsList>
				)}
			>
				<TabsPanel value={value}>
					<CodeBlock>
						<Around lines={before} shown={whole} />
						<Lines lines={lines} tabs={whole} />
						<Around lines={after} shown={whole} />
					</CodeBlock>
				</TabsPanel>
			</CodeBox>
		</Tabs>
	);
}

/** Keeps something where it is on the screen, while the examples above it get higher or lower. */
function hold(element: Element): void {
	const { top } = element.getBoundingClientRect(), start = performance.now();
	requestAnimationFrame(function follow() {
		scrollBy({ top: element.getBoundingClientRect().top - top, behavior: "instant" });
		if (performance.now() - start < 400) requestAnimationFrame(follow);
	});
}

/** Lines that are only there in the whole script. */
function Around({ lines, shown }: { lines: Piece[][]; shown: boolean }): ReactElement {
	return (
		<span className={cn("block overflow-hidden transition-[height,opacity,visibility] duration-300 ease-in-out", !shown && "invisible opacity-0")} style={{ height: shown ? lines.length * 24 : 0 }}>
			<Lines lines={lines} />
		</span>
	);
}

/** The lines of code. When it has tabs, each line is two of them further to the right. */
function Lines({ lines, tabs }: { lines: Piece[][]; tabs?: boolean }): ReactElement {
	return (
		<>
			{lines.map((pieces, index) => (
				<Fragment key={index}>
					{tabs === undefined || pieces.length === 0 ? <Pieces pieces={pieces} /> : (
						<>
							<span className={cn("inline-block h-6 overflow-hidden align-top transition-[width] duration-300 ease-in-out", tabs ? "w-16" : "invisible w-0")}>{"\t\t"}</span>
							{/* A box of its own, because tabs in it have to start from there */}
							<span className="inline-block align-top"><Pieces pieces={pieces} /></span>
						</>
					)}
					{index < lines.length - 1 && "\n"}
				</Fragment>
			))}
		</>
	);
}
