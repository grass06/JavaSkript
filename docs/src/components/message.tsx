import { type CSSProperties, type ReactElement, type ReactNode, useId } from "react";
import { type MessagePart, type MessageStyle, parseMessage } from "../minimessage.ts";
import { cn } from "../ui/cn.ts";
import { toast } from "../ui/toast.tsx";
import { createTooltips, Tip, Tooltips } from "../ui/tooltip.tsx";

const CLICKS: Record<string, (value: string) => string> = {
	run_command: value => `This uses ${value}`,
	suggest_command: value => `This writes "${value}" for you`,
	open_url: value => `This opens ${value}`,
	copy_to_clipboard: value => `This copies "${value}"`,
};

const hints = createTooltips();

/** Whether there's something in a message that you can point at or click on. */
export function doesSomething(text: string): boolean {
	return parseMessage(text).some(part => part.click || part.hint !== undefined);
}

/** A message like players see it. In here you can point at things and click on them too. */
export function Message({ text }: { text: string }): ReactNode {
	return parseMessage(text).map((part, index) => <Part key={index} part={part} />);
}

function Part({ part: { text, hint, click, ...style } }: { part: MessagePart }): ReactElement {
	const id = useId();
	const content = <Styled className="minecraft" style={style}>{text}</Styled>;
	if (hint === undefined && !click) return content;
	const onClick = (event: React.MouseEvent) => {
		if (click) toast(CLICKS[click.action]!(click.value), event.currentTarget);
		else hints.open(id); // On a phone you can't point at it
	};
	if (hint === undefined) return <button onClick={onClick} type="button">{content}</button>;
	return <Tip closeOnClick={click !== undefined} delay={0} handle={hints} id={id} onClick={onClick} text={<Message text={hint} />}>{content}</Tip>;
}

/** What pops up when you point at a message, with the colors it has in the game. */
export function Hints(): ReactElement {
	return <Tooltips className="border-[#2D0A63] bg-[#100010]" handle={hints} />;
}

/** Text with the color and style of a message. */
export function Styled({ style: { color, bold, italic, underlined, struck }, className, children }: { style: MessageStyle; className?: string; children: ReactNode }): ReactElement {
	const lines = [underlined && "underline", struck && "line-through"].filter(line => line).join(" ");
	const css: CSSProperties = { color, textDecoration: lines ? `${lines} 2px` : undefined, fontStyle: italic ? "italic" : undefined, fontSynthesis: italic ? "style" : undefined };
	return <span className={cn(bold && "bold", className)} style={css}>{children}</span>;
}
