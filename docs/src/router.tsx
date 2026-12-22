import { createContext, useContext, useEffect, useMemo, useState, type ComponentProps, type ReactElement, type ReactNode } from "react";
import { flushSync } from "react-dom";
import { pathIn } from "./routes.ts";

interface Place {
	path: string;
	/** False for the page that you opened first. Only the ones after that move in. */
	moved: boolean;
}

const BASE = import.meta.env.BASE_URL;
const RouterContext = createContext<Place & { go: (path: string) => void }>({ path: "/", moved: false, go() {} });

export function useRouter() {
	return useContext(RouterContext);
}

/** Changes the page without loading it again. */
export function Router({ path, children }: { path: string; children: ReactNode }): ReactElement {
	const [place, setPlace] = useState<Place>({ path, moved: false });

	useEffect(() => {
		// It has to be there right away, because then the browser scrolls to where you were
		const back = () => flushSync(() => setPlace(place => move(place, pathIn(location.pathname, BASE))));
		addEventListener("popstate", back);
		return () => removeEventListener("popstate", back);
	}, []);

	const router = useMemo(() => ({
		...place,
		go(path: string) {
			if (path !== place.path) history.pushState(null, "", addressOf(path));
			flushSync(() => setPlace(place => move(place, path)));
			scrollTo(0, 0);
		},
	}), [place]);
	return <RouterContext value={router}>{children}</RouterContext>;
}

function move(place: Place, path: string): Place {
	return place.path === path ? place : { path, moved: true };
}

export function addressOf(path: string): string {
	return BASE + path.slice(1);
}

/** A link to a page of the docs, like "/events/cancel". */
export function Link({ to, onClick, ...props }: Omit<ComponentProps<"a">, "href"> & { to: string }): ReactElement {
	const { go } = useRouter();
	return (
		<a
			{...props}
			href={addressOf(to)}
			onClick={event => {
				onClick?.(event);
				// With a key it's for a new tab or window
				if (event.defaultPrevented || event.button !== 0 || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) return;
				event.preventDefault();
				go(to);
			}}
		/>
	);
}
