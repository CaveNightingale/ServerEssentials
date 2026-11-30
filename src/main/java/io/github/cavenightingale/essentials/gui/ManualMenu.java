package io.github.cavenightingale.essentials.gui;

import io.github.cavenightingale.essentials.commands.GuiCommand;
import io.github.cavenightingale.essentials.commands.ManCommand;
import io.github.cavenightingale.essentials.gui.MenuDialog.Screen;
import io.github.cavenightingale.essentials.text.TextLibrary.Link;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;

import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

public final class ManualMenu {
	private ManualMenu() {}

	public static void open(PlayerMenu menu) {
		if (menu.canReadManual(false) && ManCommand.hasHomePage()) {
			menu.execute(GuiCommand.MANUAL_COMMAND);
		} else {
			menu.unavailable();
			menu.restoreBedrockManual();
		}
	}

	public static void show(PlayerMenu menu, String shownEntry, List<Component> lines, List<Link> links) {
		MenuDialog manual = new MenuDialog(shownEntry.isEmpty() ? Screen.MANUAL.title() : formats.guiManualEntry.format(shownEntry));
		if (!lines.isEmpty()) {
			MutableComponent body = Component.empty();
			for (int i = 0; i < lines.size(); i++) {
				if (i > 0) {
					body.append("\n");
				}
				body.append(lines.get(i));
			}
			manual.message(body);
		}
		if (menu.isBedrock()) {
			for (Link link : links) {
				addButton(manual, menu, link, () -> show(menu, shownEntry, lines, links));
			}
		}
		if (!shownEntry.isEmpty() && menu.canReadManual(false) && ManCommand.hasHomePage()) {
			menu.show(manual, formats.guiManualHome.format(), () -> open(menu));
		} else {
			menu.show(manual, formats.guiBackToMain.format(), menu::openMain);
		}
	}

	private static void addButton(MenuDialog manual, PlayerMenu menu, Link link, Runnable back) {
		String value = link.value();
		if (value == null) {
			return;
		}
		String command = GuiCommand.MANUAL_COMMAND;
		boolean jumpsToEntry = link.action() instanceof ClickEvent.RunCommand
				&& (value.equals(command) || value.startsWith(command + " "));
		Component label = link.label().getString().isBlank() ? Component.literal(value) : link.label();
		if (jumpsToEntry) {
			manual.button(label, () -> menu.execute(value));
		} else {
			Component hint = switch (link.action()) {
				case ClickEvent.OpenUrl ignored -> formats.guiCopyUrl.format();
				case ClickEvent.CopyToClipboard ignored -> formats.guiCopyText.format();
				default -> formats.guiCopyCommand.format();
			};
			manual.button(label, () -> menu.showCopyableText(label, hint, value, back));
		}
	}
}
