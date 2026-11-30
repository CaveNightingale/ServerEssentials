package io.github.cavenightingale.essentials.gui;

import io.github.cavenightingale.essentials.gui.MenuDialog.FormAction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.dialog.Input;
import net.minecraft.server.dialog.input.BooleanInput;
import net.minecraft.server.dialog.input.TextInput;
import net.minecraft.server.level.ServerPlayer;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public final class BedrockForms {
	private BedrockForms() {}

	public static boolean send(ServerPlayer player, Component title, List<Component> messages, List<Input> inputs,
			List<FormAction> actions, FormAction back, Consumer<Runnable> onResponse, Runnable onClose) {
		String content = messages.stream().map(Component::getString).collect(Collectors.joining("\n"));
		if (inputs.isEmpty()) {
			var form = SimpleForm.builder().title(title.getString()).content(content);
			if (actions.isEmpty()) {
				form.button(CommonComponents.GUI_OK.getString());
			} else {
				actions.forEach(action -> form.button(action.label()));
			}
			form.validResultHandler(result -> {
				int index = result.clickedButtonId();
				if (index >= 0 && index < actions.size()) {
					onResponse.accept(() -> actions.get(index).handler().accept(player, new CompoundTag()));
				} else {
					onClose.run();
				}
			}).closedOrInvalidResultHandler(onClose);
			return FloodgateApi.getInstance().sendForm(player.getUUID(), form.build());
		}

		var form = CustomForm.builder().title(title.getString());
		int inputOffset = content.isEmpty() ? 0 : 1;
		if (inputOffset != 0) {
			form.label(content);
		}
		for (Input input : inputs) {
			switch (input.control()) {
				case TextInput text -> form.input(text.label().getString(), "", text.initial());
				case BooleanInput toggle -> form.toggle(toggle.label().getString(), toggle.initial());
				default -> throw new IllegalStateException("Unsupported Bedrock form input: " + input.control());
			}
		}
		List<FormAction> submit = actions.stream().filter(action -> action != back).toList();
		if (submit.size() == 1) {
			form.label(submit.getFirst().label());
		} else if (submit.size() > 1) {
			form.dropdown("", submit.stream().map(FormAction::label).toList());
		}
		form.validResultHandler(result -> {
			int choice = submit.size() <= 1 ? 0 : result.asDropdown(inputOffset + inputs.size());
			if (choice < 0 || choice >= submit.size()) {
				onClose.run();
				return;
			}
			CompoundTag data = new CompoundTag();
			for (int index = 0; index < inputs.size(); index++) {
				Input input = inputs.get(index);
				int responseIndex = inputOffset + index;
				switch (input.control()) {
					case TextInput text -> {
						String value = Objects.requireNonNullElse(result.asInput(responseIndex), "");
						int end = Math.min(value.length(), text.maxLength());
						if (end > 0 && end < value.length() && Character.isHighSurrogate(value.charAt(end - 1))) {
							end--;
						}
						data.putString(input.key(), value.substring(0, end));
					}
					case BooleanInput ignored -> data.putBoolean(input.key(), result.asToggle(responseIndex));
					default -> throw new IllegalStateException("Unsupported Bedrock form input: " + input.control());
				}
			}
			onResponse.accept(() -> submit.get(choice).handler().accept(player, data));
		}).closedResultHandler(() -> {
			if (back == null) {
				onClose.run();
			} else {
				onResponse.accept(() -> back.handler().accept(player, new CompoundTag()));
			}
		}).invalidResultHandler(onClose);
		return FloodgateApi.getInstance().sendForm(player.getUUID(), form.build());
	}
}
