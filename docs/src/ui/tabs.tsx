// From coss ui (https://coss.com/ui), changed for the colors and the font here. See LICENSE.
import { Tabs as TabsPrimitive } from "@base-ui/react/tabs";
import type { ReactElement } from "react";
import { cn } from "./cn.ts";

export const Tabs = TabsPrimitive.Root;
export const TabsPanel = TabsPrimitive.Panel;

export function TabsList({ className, children, ...props }: TabsPrimitive.List.Props): ReactElement {
	return (
		<TabsPrimitive.List className={cn("relative z-0 flex w-fit", className)} {...props}>
			{children}
			<TabsPrimitive.Indicator
				className="absolute bottom-0 left-0 -z-1 h-(--active-tab-height) w-(--active-tab-width) translate-x-(--active-tab-left) border-b border-accent bg-selected transition-[width,translate] duration-200 ease-in-out"
				renderBeforeHydration
			/>
		</TabsPrimitive.List>
	);
}

export function TabsTab({ className, ...props }: TabsPrimitive.Tab.Props): ReactElement {
	return (
		<TabsPrimitive.Tab
			className={cn("flex h-9 shrink-0 items-center px-3 whitespace-nowrap text-muted transition-colors hover:text-white focus-visible:-outline-offset-2 data-active:text-white max-sm:px-1.5", className)}
			// On a phone the list can be wider than the screen
			onClick={event => event.currentTarget.scrollIntoView({ behavior: "smooth", block: "nearest", inline: "nearest" })}
			{...props}
		/>
	);
}
