// From coss ui (https://coss.com/ui), changed for the colors and the font here. See LICENSE.
import { mergeProps } from "@base-ui/react/merge-props";
import { useRender } from "@base-ui/react/use-render";
import type { ReactElement } from "react";
import { cn } from "./cn.ts";

const VARIANTS = {
	default: "border-accent-dark bg-accent-dark text-background hover:border-accent hover:bg-accent",
	outline: "bg-panel text-white hover:bg-hover active:bg-selected data-popup-open:bg-hover",
	ghost: "border-transparent text-muted hover:bg-hover hover:text-white active:bg-selected data-popup-open:bg-hover data-popup-open:text-white",
};
const SIZES = {
	default: "h-8 px-2",
	large: "h-10 px-4",
	icon: "size-8",
};

export interface ButtonProps extends useRender.ComponentProps<"button"> {
	variant?: keyof typeof VARIANTS;
	size?: keyof typeof SIZES;
}

export function Button({ className, variant = "outline", size = "default", render, ...props }: ButtonProps): ReactElement {
	const own = {
		className: cn("relative inline-flex shrink-0 items-center justify-center gap-2 border whitespace-nowrap transition-colors duration-100", VARIANTS[variant], SIZES[size], className),
		...(render ? {} : { type: "button" as const }),
	};
	return useRender({ defaultTagName: "button", props: mergeProps<"button">(own, props), render });
}
