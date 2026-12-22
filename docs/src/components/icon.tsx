import type { ReactElement } from "react";
import { DRAWINGS, type IconName, pathOf, pixelsOf } from "../pixels.ts";
import { cn } from "../ui/cn.ts";

/** An icon in the color of the text around it. */
export function Icon({ name, className }: { name: IconName; className?: string }): ReactElement {
	return (
		<Drawing className={className} name={name}>
			<path d={pathOf(DRAWINGS[name])} />
		</Drawing>
	);
}

/** An icon that can turn into another one. Each of its pixels goes to a new place. */
export function ChangingIcon({ from, to, changed }: { from: IconName; to: IconName; changed: boolean }): ReactElement {
	const before = pixelsOf(DRAWINGS[from]), after = pixelsOf(DRAWINGS[to]);
	const now = changed ? after : before;
	return (
		<Drawing name={from}>
			{Array.from({ length: Math.max(before.length, after.length) }, (_, index, { length } = before) => {
				const { x, y } = now[index % now.length]!;
				return <rect className="transition-transform duration-300 ease-in-out" height={1} key={index} style={{ transform: `translate(${x}px, ${y}px)`, transitionDelay: `${(index / length) * 80}ms` }} width={1} />;
			})}
		</Drawing>
	);
}

function Drawing({ name, className, children }: { name: IconName; className?: string; children: React.ReactNode }): ReactElement {
	const rows = DRAWINGS[name], width = rows[0]!.length, height = rows.length;
	return (
		<svg aria-hidden="true" className={cn("pointer-events-none shrink-0 overflow-visible", className)} fill="currentColor" height={height * 2} shapeRendering="crispEdges" viewBox={`0 0 ${width} ${height}`} width={width * 2}>
			{children}
		</svg>
	);
}
