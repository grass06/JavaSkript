// From coss ui (https://coss.com/ui), changed for the colors and the font here. See LICENSE.
import { Autocomplete } from "@base-ui/react/autocomplete";
import { Dialog } from "@base-ui/react/dialog";
import type { ComponentProps, ReactElement } from "react";
import { Icon } from "../components/icon.tsx";
import { cn } from "./cn.ts";
import { ScrollArea } from "./scroll-area.tsx";

export const CommandDialog = Dialog.Root;
export const CommandEmpty = Autocomplete.Empty;

export function CommandDialogPopup({ children, ...props }: Dialog.Popup.Props): ReactElement {
	return (
		<Dialog.Portal>
			<Dialog.Backdrop className="fixed inset-0 z-50 bg-black/60 backdrop-blur-sm transition-opacity duration-200 data-ending-style:opacity-0 data-starting-style:opacity-0" />
			<Dialog.Viewport className="fixed inset-0 z-50 px-3 py-[max(12px,round(down,10dvh,1px))]">
				<Dialog.Popup
					className="middle-[760px] flex max-h-full min-h-0 flex-col border bg-background transition-[scale,opacity,translate] duration-200 ease-in-out outline-none data-ending-style:-translate-y-2 data-ending-style:scale-98 data-ending-style:opacity-0 data-starting-style:-translate-y-2 data-starting-style:scale-98 data-starting-style:opacity-0"
					{...props}
				>
					{children}
				</Dialog.Popup>
			</Dialog.Viewport>
		</Dialog.Portal>
	);
}

export function Command<Item>(props: Omit<Autocomplete.Root.Props<Item>, "items"> & { items: readonly Item[] }): ReactElement {
	return <Autocomplete.Root autoHighlight="always" inline keepHighlight open {...props} />;
}

export function CommandInput(props: Autocomplete.Input.Props): ReactElement {
	return (
		<Autocomplete.InputGroup className="relative m-1.5 flex h-9 shrink-0 cursor-text items-center gap-2 border border-accent bg-panel px-2 text-muted">
			<Icon name="search" />
			<Autocomplete.Input autoFocus className="h-full min-w-0 flex-1 bg-transparent text-white outline-none placeholder:text-muted" spellCheck={false} {...props} />
		</Autocomplete.InputGroup>
	);
}

export function CommandList({ className, ...props }: Autocomplete.List.Props): ReactElement {
	return (
		<ScrollArea className="flex max-h-[min(100dvh,560px)] flex-col">
			<Autocomplete.List className={cn("scroll-py-2 not-empty:py-2", className)} {...props} />
		</ScrollArea>
	);
}

export function CommandItem({ className, ...props }: Autocomplete.Item.Props): ReactElement {
	return <Autocomplete.Item className={cn("flex h-7 items-center border-l-4 border-transparent px-2.5 whitespace-nowrap outline-none data-highlighted:border-accent data-highlighted:bg-selected", className)} {...props} />;
}

export function CommandFooter({ className, ...props }: ComponentProps<"div">): ReactElement {
	return <div className={cn("flex h-10 shrink-0 items-center justify-between gap-4 border-t bg-panel px-3 text-muted", className)} {...props} />;
}
