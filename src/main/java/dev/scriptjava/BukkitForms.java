package dev.scriptjava;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput.OptionEntry;
import io.papermc.paper.registry.data.dialog.input.TextDialogInput.MultilineOptions;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.util.List;
import java.util.stream.IntStream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.entity.Player;

/** Turns forms into Minecraft's own dialogs. */
final class BukkitForms {
	private static final int COLUMNS = 2;
	/** In pixels, for text with more than one line. */
	private static final int HEIGHT = 80;
	/** With the usual settings, a game never has less room than this. */
	private static final int CODE_WIDTH = 400;
	private static final int CODE_HEIGHT = 170;
	private static final int CODE_COLUMNS = 4;
	private static final int CODE_BUTTON = CODE_WIDTH / CODE_COLUMNS - 2;
	private static final ClickCallback.Options ONCE = ClickCallback.Options.builder().uses(1).build();

	private BukkitForms() {}

	static void show(Player player, Form form) {
		List<ActionButton> buttons = form.buttons.stream().map(button -> ActionButton.builder(Script.textFor(player, button.text()))
				.action(DialogAction.customClick((sent, _) -> form.clicked(player, button, sent), ONCE)).build()).toList();
		player.showDialog(Dialog.create(dialog -> dialog.empty()
				.base(DialogBase.builder(Script.textFor(player, form.title))
						.body(form.lines.stream().map(line -> DialogBody.plainMessage(Script.textFor(player, line))).toList())
						.inputs(form.fields.stream().map(field -> input(field, Script.textFor(player, field.label()))).toList())
						.build())
				// Other types than this one press a button when someone uses Escape.
				.type(form.escapePressesLast ? DialogType.confirmation(buttons.getFirst(), buttons.getLast())
						: DialogType.multiAction(buttons).columns(Math.min(COLUMNS, buttons.size())).build())));
	}

	static void show(Player player, CodeWindow window) {
		String code = window.code();
		List<ActionButton> buttons = window.buttons().entrySet().stream().map(button -> ActionButton.builder(Component.text(button.getKey()))
				.width(CODE_BUTTON).action(DialogAction.customClick((sent, _) -> {
					String typed = code == null ? "" : sent.getText("code");
					button.getValue().accept(typed == null ? code : typed);
				}, ONCE)).build()).toList();
		player.showDialog(Dialog.create(dialog -> dialog.empty()
				.base(DialogBase.builder(Component.text(window.title()))
						// Until the answer is there, so that it doesn't close and open again.
						.afterAction(DialogBase.DialogAfterAction.WAIT_FOR_RESPONSE)
						.body(window.lines().stream().map(line -> DialogBody.plainMessage(line, CODE_WIDTH)).toList())
						.inputs(code == null ? List.of() : List.of(DialogInput.text("code", Component.empty()).labelVisible(false)
								.width(CODE_WIDTH).initial(code).maxLength(EditedFile.MOST)
								.multiline(MultilineOptions.create(null, CODE_HEIGHT)).build()))
						.build())
				.type(DialogType.multiAction(buttons.subList(0, buttons.size() - 1), buttons.getLast(), CODE_COLUMNS))));
	}

	private static DialogInput input(Form.Field field, Component label) {
		return switch (field) {
			case Form.Text text -> DialogInput.text(text.name(), label).initial(text.start()).maxLength(text.most())
					.multiline(text.isLong() ? MultilineOptions.create(null, HEIGHT) : null).build();
			case Form.Checkbox checkbox -> DialogInput.bool(checkbox.name(), label).initial(checkbox.start()).build();
			case Form.Slider slider -> DialogInput.numberRange(slider.name(), label, slider.lowest(), slider.highest())
					.step(1f).initial((float) slider.start()).build();
			case Form.Choice choice -> DialogInput.singleOption(choice.name(), label, IntStream.range(0, choice.options().size())
					.mapToObj(i -> OptionEntry.create(choice.answers().get(i), Script.text(choice.options().get(i)), i == 0)).toList()).build();
		};
	}
}
