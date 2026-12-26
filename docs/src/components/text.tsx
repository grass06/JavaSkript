import type { ReactElement, ReactNode } from "react";
import type { Text, Topic } from "../content.ts";
import { styleOfTag } from "../minimessage.ts";
import { Link } from "../router.tsx";
import { plain } from "../search.ts";
import { topicAt } from "../site.ts";
import { cn } from "../ui/cn.ts";
import { createPreviews, PreviewCard, PreviewCardTrigger } from "../ui/preview-card.tsx";
import { Styled } from "./message.tsx";

const LINK = "text-accent underline decoration-accent-dark decoration-2 underline-offset-4 transition-colors hover:text-white hover:decoration-accent";

/** Text that can have code, bold parts and links in it. */
export function RichText({ parts }: { parts: Text[] }): ReactNode {
	return parts.map((part, index) => {
		if (typeof part === "string") return part;
		if (part.type === "code") return <Code key={index} text={part.text} />;
		if (part.type === "bold") return <strong className="font-normal text-white" key={index}><RichText parts={part.parts} /></strong>;
		return <TextLink key={index} to={part.to}><RichText parts={part.parts} /></TextLink>;
	});
}

/** Code between text. The name of a color or a style looks like what it does. */
export function Code({ text, className }: { text: string; className?: string }): ReactElement {
	const style = styleOfTag(text);
	return <code className={cn("bg-panel px-1.5 py-0.5 text-white in-[a]:text-inherit", className)}>{style ? <Styled style={style}>{text}</Styled> : withMinus(text)}</code>;
}

/** A line may end after a "-", but the one in front of a name belongs to it: "-Welcome.java". */
function withMinus(text: string): ReactNode {
	return text.split(/(-[\w.]+)/).map((part, index) => index % 2 ? <span className="whitespace-nowrap" key={index}>{part}</span> : part);
}

const previews = createPreviews<Topic>();

/** A link to another topic shows what's there when you point at it. */
export function TextLink({ to, children }: { to: string; children: ReactNode }): ReactElement {
	const topic = topicAt(to);
	if (!topic) return <a className={LINK} href={to}>{children}</a>;
	return <PreviewCardTrigger className={LINK} handle={previews} payload={topic} render={<Link to={to} />}>{children}</PreviewCardTrigger>;
}

export function Previews(): ReactElement {
	return (
		<PreviewCard handle={previews}>
			{topic => {
				const text = topic.blocks.find(block => block.type === "text");
				return (
					<>
						<TopicName topic={topic} />
						{text && <p className="line-clamp-3 text-muted">{plain(text.parts)}</p>}
					</>
				);
			}}
		</PreviewCard>
	);
}

/** Like a file in a folder: "events/cancel". */
export function TopicName({ topic }: { topic: Topic }): ReactElement {
	return <span className="text-white wrap-anywhere"><span className="text-faint">{topic.group}/</span>{topic.name}</span>;
}
