// From coss ui (https://coss.com/ui), changed for the colors and the font here. See LICENSE.
import { PreviewCard as PreviewCardPrimitive } from "@base-ui/react/preview-card";
import type { ReactElement, ReactNode } from "react";

export const createPreviews = PreviewCardPrimitive.createHandle;
export const PreviewCardTrigger = PreviewCardPrimitive.Trigger;

/** A card with a look at where a link goes. */
export function PreviewCard<Payload>({ handle, children }: { handle: PreviewCardPrimitive.Handle<Payload>; children: (payload: Payload) => ReactNode }): ReactElement {
	return (
		<PreviewCardPrimitive.Root handle={handle}>
			{({ payload }) => (
				<PreviewCardPrimitive.Portal>
					<PreviewCardPrimitive.Positioner className="z-50" collisionPadding={14} sideOffset={6}>
						<PreviewCardPrimitive.Popup className="w-90 max-w-(--available-width) origin-(--transform-origin) border bg-panel px-3 py-2 transition-[scale,opacity] data-ending-style:scale-98 data-ending-style:opacity-0 data-starting-style:scale-98 data-starting-style:opacity-0">
							{payload !== undefined && children(payload)}
						</PreviewCardPrimitive.Popup>
					</PreviewCardPrimitive.Positioner>
				</PreviewCardPrimitive.Portal>
			)}
		</PreviewCardPrimitive.Root>
	);
}
