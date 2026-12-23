import { type ReactElement, useState } from "react";
import type { Topic } from "../content.ts";
import { Link } from "../router.tsx";
import { DOWNLOAD, GITHUB, groups, topicAt, topics } from "../site.ts";
import { Button } from "../ui/button.tsx";
import { Tabs, TabsList, TabsPanel, TabsTab } from "../ui/tabs.tsx";
import { Blocks } from "./blocks.tsx";
import { CodeBlock, CodeBox, Highlighted } from "./code.tsx";
import { Icon } from "./icon.tsx";
import { Code, TextLink, TopicName } from "./text.tsx";

export function TopicPage({ topic, moved }: { topic: Topic; moved: boolean }): ReactElement {
	const place = topics.indexOf(topic);
	return (
		<>
			<p className="text-muted">{topic.group}/</p>
			<h1 className="mb-3 text-lg text-white wrap-break-word">{topic.name}</h1>
			<Blocks blocks={topic.blocks} moved={moved} />
			<nav aria-label="Next to this" className="mt-10 grid gap-2 sm:grid-cols-[round(down,50%-4px,1px)_minmax(0,1fr)]">
				<Neighbor side="left" topic={topics[place - 1]} />
				<Neighbor side="right" topic={topics[place + 1]} />
			</nav>
		</>
	);
}

function Neighbor({ topic, side }: { topic: Topic | undefined; side: "left" | "right" }): ReactElement {
	if (!topic) return <span />;
	const arrow = <Icon className={`text-accent transition-transform ${side === "left" ? "group-hover/neighbor:-translate-x-1" : "group-hover/neighbor:translate-x-1"}`} name={side} />;
	return (
		<Link className={`group/neighbor flex min-h-11 items-center gap-3 border bg-panel px-3 py-1.5 transition-colors duration-100 hover:bg-hover ${side === "right" ? "justify-end text-right" : ""}`} rel={side === "left" ? "prev" : "next"} to={topic.path}>
			{side === "left" && arrow}
			<TopicName topic={topic} />
			{side === "right" && arrow}
		</Link>
	);
}

/** What the first page shows, without having to look for it. */
const SHOWN = Object.entries({
	event: "/events/listen",
	command: "/commands/make-one",
	timer: "/time/every",
	variable: "/variables/set-and-get",
}).map(([name, path]) => {
	const topic = topicAt(path), example = topic?.blocks.find(block => block.type === "example");
	if (!topic || !example?.part) throw new Error(`The first page can't show an example from ${path}`);
	return { name, topic, code: example.part };
});

export function HomePage(): ReactElement {
	return (
		<>
			<h1 className="text-xl text-accent max-[342px]:text-lg">script.java</h1>
			<p className="my-3 max-w-220">
				Scripts for your Minecraft server, written in Java. Put a <Code text=".java" /> file in a folder, use <Code text="/script reload" />, and it runs. You don't have to build anything or restart the server.
			</p>
			<p className="my-3 max-w-220">
				There's an example here for everything it can do. Do you know Skript? Then see <TextLink to="/start/from-skript">how it looks in Java</TextLink>.
			</p>
			<p className="my-6 flex flex-wrap gap-3">
				<Button className="group/start" render={<Link to="/start/install" />} size="large" variant="default">Get started<Icon className="transition-transform group-hover/start:translate-x-1" name="right" /></Button>
				<Button render={<a href={DOWNLOAD} />} size="large">Download<Icon name="download" /></Button>
			</p>
			<Shown />
			<h2 className="mt-12 mb-3 text-lg text-white">Everything</h2>
			<div className="columns-whole">
				{groups.map(group => (
					<section className="mb-4 break-inside-avoid border" key={group.name}>
						<div className="border-b bg-panel px-3 py-1.5">
							<h3 className="text-accent">{group.name}</h3>
							<p className="text-muted">{group.about}</p>
						</div>
						<ul className="py-1">
							{group.topics.map(topic => (
								<li key={topic.path}><Link className="block truncate border-l-4 border-transparent px-2 text-white transition-colors duration-100 hover:border-accent hover:bg-selected" to={topic.path}>{topic.name}</Link></li>
							))}
						</ul>
					</section>
				))}
			</div>
		</>
	);
}

function Shown(): ReactElement {
	const [shown, setShown] = useState(SHOWN[0]!);
	const lines = Math.max(...SHOWN.map(({ code }) => code.split("\n").length));
	return (
		<Tabs onValueChange={name => setShown(SHOWN.find(shown => shown.name === name)!)} value={shown.name}>
			<CodeBox copy={`${shown.code}\n`} title={<TabsList aria-label="Examples">{SHOWN.map(({ name }) => <TabsTab key={name} value={name}>{name}</TabsTab>)}</TabsList>}>
				{SHOWN.map(({ name, code }) => (
					<TabsPanel className="animate-rise" key={name} style={{ minHeight: lines * 24 + 24 }} value={name}>
						<CodeBlock><Highlighted code={code} language="java" /></CodeBlock>
					</TabsPanel>
				))}
			</CodeBox>
			<p>More about this: <TextLink to={shown.topic.path}>{shown.topic.group}/{shown.topic.name}</TextLink></p>
		</Tabs>
	);
}

export function NotFoundPage({ onSearch }: { onSearch: () => void }): ReactElement {
	return (
		<>
			<h1 className="text-lg text-white">There's nothing here</h1>
			<p className="my-3">Maybe it has another name now.</p>
			<p className="my-6 flex flex-wrap gap-3">
				<Button data-script onClick={onSearch} size="large" variant="default"><Icon name="search" />Search</Button>
				<Button render={<Link to="/" />} size="large">Go to the first page</Button>
			</p>
		</>
	);
}

export function Footer({ topic }: { topic: Topic | undefined }): ReactElement {
	return (
		<footer className="mt-16 border-t pt-3 text-muted *:my-3 *:max-w-220">
			{topic && <p>Is something wrong or missing? <TextLink to={`${GITHUB}/edit/main/docs/content/${topic.group}.md`}>Change this page</TextLink> on GitHub.</p>}
			<p>script.java is made by <TextLink to="https://github.com/grass06">grass06</TextLink>. It isn't an official Minecraft product, and it's not approved by or connected with Mojang or Microsoft.</p>
			<p>
				The font is <TextLink to="https://github.com/IdreesInc/Minecraft-Font">Minecraft by Idrees Hassan</TextLink>, under the <TextLink to={`${import.meta.env.BASE_URL}fonts/LICENSE.txt`}>SIL Open Font License</TextLink>. It's changed a little here, so the letters stay sharp. Things on this page move thanks to <TextLink to="https://coss.com/ui">coss ui</TextLink> and <TextLink to="https://base-ui.com">Base UI</TextLink>, and these are <TextLink to={`${import.meta.env.BASE_URL}licenses.txt`}>all licenses</TextLink>.
			</p>
		</footer>
	);
}
