import { useSyncExternalStore } from "react";

// Whether you want to see short examples as a whole script. That counts for all of them, also the next time.

const KEY = "script.java.whole";
const listeners = new Set<() => void>();
let whole: boolean | undefined;

export function useWhole(): [boolean, (whole: boolean) => void] {
	return [useSyncExternalStore(subscribe, read, () => false), set];
}

function subscribe(listener: () => void): () => void {
	listeners.add(listener);
	return () => listeners.delete(listener);
}

function read(): boolean {
	if (whole === undefined) {
		try {
			whole = localStorage.getItem(KEY) === "true";
		} catch {
			whole = false; // The browser doesn't let pages save anything
		}
	}
	return whole;
}

function set(value: boolean): void {
	whole = value;
	try {
		localStorage.setItem(KEY, String(value));
	} catch {
		// Then it's only until you close the page
	}
	for (const listener of listeners) listener();
}
