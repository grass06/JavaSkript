// From coss ui (https://coss.com/ui), changed for the colors and the font here. See LICENSE.
import { Drawer as DrawerPrimitive } from "@base-ui/react/drawer";
import type { ReactElement } from "react";

export const DrawerTrigger = DrawerPrimitive.Trigger;

/** Slides in from the left, below the header. It closes when you swipe it back. */
export function Drawer(props: DrawerPrimitive.Root.Props): ReactElement {
	return <DrawerPrimitive.Root swipeDirection="left" {...props} />;
}

export function DrawerPopup({ children, ...props }: DrawerPrimitive.Popup.Props): ReactElement {
	return (
		<DrawerPrimitive.Portal>
			<DrawerPrimitive.Backdrop className="fixed inset-x-0 top-11 bottom-0 z-10 bg-black/60 opacity-[calc(1-var(--drawer-swipe-progress))] backdrop-blur-sm transition-opacity duration-450 ease-drawer data-ending-style:opacity-0 data-ending-style:duration-[calc(var(--drawer-swipe-strength)*400ms)] data-starting-style:opacity-0 data-swiping:duration-0" />
			<DrawerPrimitive.Viewport className="fixed inset-x-0 top-11 bottom-0 z-10 flex justify-start">
				<DrawerPrimitive.Popup
					className="h-full w-[calc(100%-48px)] max-w-86 translate-x-(--drawer-swipe-movement-x) border-r bg-background transition-[translate] duration-450 ease-drawer outline-none data-ending-style:-translate-x-full data-ending-style:duration-[calc(var(--drawer-swipe-strength)*400ms)] data-starting-style:-translate-x-full data-swiping:select-none"
					{...props}
				>
					{children}
				</DrawerPrimitive.Popup>
			</DrawerPrimitive.Viewport>
		</DrawerPrimitive.Portal>
	);
}
