// From coss ui (https://coss.com/ui), changed for the colors and the font here. See LICENSE.
import { Accordion as AccordionPrimitive } from "@base-ui/react/accordion";
import type { ReactElement } from "react";
import { Icon } from "../components/icon.tsx";

export function Accordion(props: AccordionPrimitive.Root.Props): ReactElement {
	return <AccordionPrimitive.Root className="border" hiddenUntilFound multiple {...props} />;
}

export function AccordionItem(props: AccordionPrimitive.Item.Props): ReactElement {
	return <AccordionPrimitive.Item className="not-first:border-t" {...props} />;
}

export function AccordionTrigger({ children, ...props }: AccordionPrimitive.Trigger.Props): ReactElement {
	return (
		<AccordionPrimitive.Header render={<h2 />}>
			<AccordionPrimitive.Trigger className="group/trigger flex h-9 w-full items-center gap-2 bg-panel px-3 text-left text-muted transition-colors hover:text-white focus-visible:-outline-offset-2 data-panel-open:text-white" {...props}>
				<Icon className="transition-transform duration-200 ease-in-out group-data-panel-open/trigger:rotate-90" name="chevron" />
				{children}
			</AccordionPrimitive.Trigger>
		</AccordionPrimitive.Header>
	);
}

export function AccordionPanel(props: AccordionPrimitive.Panel.Props): ReactElement {
	return <AccordionPrimitive.Panel className="h-(--accordion-panel-height) overflow-hidden transition-[height] duration-200 ease-in-out data-ending-style:h-0 data-starting-style:h-0" data-panel {...props} />;
}
