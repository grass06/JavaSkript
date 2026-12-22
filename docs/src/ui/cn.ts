import { clsx, type ClassValue } from "clsx";
import { twMerge } from "tailwind-merge";

/** Puts classes together. When two do the same, the last one counts. */
export function cn(...classes: ClassValue[]): string {
	return twMerge(clsx(classes));
}
