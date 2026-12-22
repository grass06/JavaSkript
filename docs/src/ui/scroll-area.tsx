// From coss ui (https://coss.com/ui), changed for the colors and the font here. See LICENSE.
import { ScrollArea as ScrollAreaPrimitive } from "@base-ui/react/scroll-area";
import type { ReactElement, ReactNode, Ref } from "react";
import { cn } from "./cn.ts";

/** Scrolls when there isn't enough space. Where there's more to see, the edge fades out. */
export function ScrollArea({ className, viewport, children }: { className?: string; viewport?: Ref<HTMLDivElement>; children: ReactNode }): ReactElement {
	return (
		<ScrollAreaPrimitive.Root className={cn("relative min-h-0", className)}>
			<ScrollAreaPrimitive.Viewport
				className="h-full max-h-[inherit] mask-t-from-[calc(100%-min(var(--fade-size),var(--scroll-area-overflow-y-start)))] mask-r-from-[calc(100%-min(var(--fade-size),var(--scroll-area-overflow-x-end)))] mask-b-from-[calc(100%-min(var(--fade-size),var(--scroll-area-overflow-y-end)))] mask-l-from-[calc(100%-min(var(--fade-size),var(--scroll-area-overflow-x-start)))] [--fade-size:32px] focus-visible:-outline-offset-2 data-has-overflow-x:overscroll-x-contain data-has-overflow-y:overscroll-y-contain"
				ref={viewport}
			>
				<ScrollAreaPrimitive.Content style={{ minWidth: 0 }}>{children}</ScrollAreaPrimitive.Content>
			</ScrollAreaPrimitive.Viewport>
			<ScrollBar orientation="vertical" />
			<ScrollBar orientation="horizontal" />
		</ScrollAreaPrimitive.Root>
	);
}

function ScrollBar({ orientation }: { orientation: "vertical" | "horizontal" }): ReactElement {
	return (
		<ScrollAreaPrimitive.Scrollbar
			className="m-1 flex opacity-0 transition-opacity delay-300 data-hovering:opacity-100 data-hovering:delay-0 data-hovering:duration-100 data-scrolling:opacity-100 data-scrolling:delay-0 data-scrolling:duration-100 data-[orientation=horizontal]:h-1.5 data-[orientation=horizontal]:flex-col data-[orientation=vertical]:w-1.5"
			orientation={orientation}
		>
			<ScrollAreaPrimitive.Thumb className="flex-1 bg-faint" />
		</ScrollAreaPrimitive.Scrollbar>
	);
}
