// From coss ui (https://coss.com/ui), changed for the colors and the font here. See LICENSE.
import type { ComponentProps, ReactElement } from "react";
import { cn } from "./cn.ts";

export function Kbd({ className, ...props }: ComponentProps<"kbd">): ReactElement {
	return <kbd className={cn("pointer-events-none inline-flex h-6 min-w-6 items-center justify-center border bg-hover px-1 leading-5 text-muted select-none", className)} {...props} />;
}
