// From coss ui (https://coss.com/ui), changed for the colors and the font here. See LICENSE.
import { Collapsible as CollapsiblePrimitive } from "@base-ui/react/collapsible";
import type { ReactElement } from "react";
import { cn } from "./cn.ts";

export const Collapsible = CollapsiblePrimitive.Root;
export const CollapsibleTrigger = CollapsiblePrimitive.Trigger;

/** The browser's own search finds what's in here too, and opens it. */
export function CollapsiblePanel({ className, ...props }: CollapsiblePrimitive.Panel.Props): ReactElement {
	return (
		<CollapsiblePrimitive.Panel
			className={cn("h-(--collapsible-panel-height) overflow-hidden transition-[height] duration-200 ease-in-out data-ending-style:h-0 data-starting-style:h-0", className)}
			data-panel
			hiddenUntilFound
			{...props}
		/>
	);
}
