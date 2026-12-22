// From coss ui (https://coss.com/ui), changed for the colors and the font here. See LICENSE.
import { Toast } from "@base-ui/react/toast";
import type { ReactElement, ReactNode } from "react";

const manager = Toast.createToastManager();

/** Shows a short text above something on the page, for a moment. */
export function toast(title: ReactNode, anchor: Element): void {
	manager.add({ id: "toast", title, positionerProps: { anchor } });
}

export function ToastProvider({ children }: { children: ReactNode }): ReactElement {
	return (
		<Toast.Provider timeout={1500} toastManager={manager}>
			{children}
			<Toasts />
		</Toast.Provider>
	);
}

function Toasts(): ReactElement {
	const { toasts } = Toast.useToastManager();
	return (
		<Toast.Portal>
			<Toast.Viewport>
				{toasts.map(toast => (
					<Toast.Positioner className="z-60 max-w-(--available-width)" collisionPadding={6} key={toast.id} sideOffset={6} toast={toast}>
						<Toast.Root className="origin-(--transform-origin) border border-accent-dark bg-selected text-white transition-[scale,opacity] data-ending-style:scale-95 data-ending-style:opacity-0 data-starting-style:scale-95 data-starting-style:opacity-0" toast={toast}>
							<Toast.Content className="px-2">
								<Toast.Title render={<p />} />
							</Toast.Content>
						</Toast.Root>
					</Toast.Positioner>
				))}
			</Toast.Viewport>
		</Toast.Portal>
	);
}
