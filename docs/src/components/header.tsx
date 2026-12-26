import { type ReactElement, useState } from "react";
import type { Topic } from "../content.ts";
import { Link } from "../router.tsx";
import { DOWNLOAD, GITHUB } from "../site.ts";
import { Button } from "../ui/button.tsx";
import { Drawer, DrawerPopup, DrawerTrigger } from "../ui/drawer.tsx";
import { Tip } from "../ui/tooltip.tsx";
import { ChangingIcon, Icon } from "./icon.tsx";
import { TopicList } from "./topic-list.tsx";

export function Header({ topic, onSearch }: { topic: Topic | undefined; onSearch: () => void }): ReactElement {
	return (
		<header className="sticky top-0 z-20 flex h-11 items-center gap-1.5 border-b bg-panel px-1.5 lg:pl-3.5">
			<Menu onSearch={onSearch} topic={topic} />
			<Link className="mr-auto whitespace-nowrap text-muted transition-colors hover:text-white max-lg:ml-1.5" to="/"><span className="text-accent">script.java</span><span className="max-[420px]:hidden"> docs</span></Link>
			<Button aria-label="Search" className="lg:hidden" data-script onClick={onSearch} size="icon"><Icon name="search" /></Button>
			<Tip render={<Button className="max-sm:hidden" render={<a href={GITHUB} />} />} text="The code of script.java">GitHub</Tip>
			<Tip render={<Button className="max-[344px]:hidden" render={<a href={DOWNLOAD} />} variant="default" />} text="The newest version">Download</Tip>
		</header>
	);
}

/** On small screens the list is behind a button. */
function Menu({ topic, onSearch }: { topic: Topic | undefined; onSearch: () => void }): ReactElement {
	const [open, setOpen] = useState(false);
	const close = () => setOpen(false);
	return (
		<Drawer onOpenChange={setOpen} open={open}>
			<DrawerTrigger render={<Button aria-label="List of examples" className="lg:hidden" data-script size="icon" />}>
				<ChangingIcon changed={open} from="menu" to="close" />
			</DrawerTrigger>
			<DrawerPopup aria-label="List of examples">
				<TopicList onPick={close} onSearch={() => { close(); onSearch(); }} topic={topic} />
			</DrawerPopup>
		</Drawer>
	);
}
