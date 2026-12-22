// From coss ui (https://coss.com/ui), changed for the colors and the font here. See LICENSE.
import { Tooltip as TooltipPrimitive } from "@base-ui/react/tooltip";
import type { ReactElement, ReactNode } from "react";
import { cn } from "./cn.ts";

export const TooltipProvider = TooltipPrimitive.Provider;
export const createTooltips = TooltipPrimitive.createHandle<ReactNode>;

const tooltips = createTooltips();

/** Something with a tooltip. */
export function Tip({ text, handle = tooltips, ...props }: Omit<TooltipPrimitive.Trigger.Props<ReactNode>, "payload"> & { text: ReactNode }): ReactElement {
	return <TooltipPrimitive.Trigger handle={handle} payload={text} {...props} />;
}

/** The tooltip of every Tip. There's only one, and it moves from one to the other. */
export function Tooltips({ handle = tooltips, className }: { handle?: TooltipPrimitive.Handle<ReactNode>; className?: string }): ReactElement {
	return (
		<TooltipPrimitive.Root handle={handle}>
			{({ payload }) => (
				<TooltipPrimitive.Portal>
					<TooltipPrimitive.Positioner className="z-50 h-(--positioner-height) w-(--positioner-width) max-w-(--available-width) transition-[top,left,right,bottom,transform] data-instant:transition-none" collisionPadding={6} sideOffset={6}>
						<TooltipPrimitive.Popup
							className={cn(
								"relative h-(--popup-height,auto) w-(--popup-width,auto) origin-(--transform-origin) border bg-panel text-white transition-[width,height,scale,opacity] data-ending-style:scale-95 data-ending-style:opacity-0 data-instant:duration-0 data-starting-style:scale-95 data-starting-style:opacity-0",
								className,
							)}
						>
							<TooltipPrimitive.Viewport className="relative size-full overflow-clip px-2 **:data-current:w-[calc(var(--popup-width)-20px)] **:data-current:opacity-100 **:data-current:transition-opacity **:data-previous:w-[calc(var(--popup-width)-20px)] **:data-previous:truncate **:data-previous:opacity-100 **:data-previous:transition-opacity **:data-current:data-ending-style:opacity-0 **:data-current:data-starting-style:opacity-0 **:data-previous:data-ending-style:opacity-0 **:data-previous:data-starting-style:opacity-0">
								{payload}
							</TooltipPrimitive.Viewport>
						</TooltipPrimitive.Popup>
					</TooltipPrimitive.Positioner>
				</TooltipPrimitive.Portal>
			)}
		</TooltipPrimitive.Root>
	);
}
