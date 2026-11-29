package io.github.cavenightingale.essentials.gui;

import io.github.cavenightingale.essentials.commands.GuiCommand;
import io.github.cavenightingale.essentials.commands.ManCommand;
import io.github.cavenightingale.essentials.gui.MenuDialog.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

public final class ManualMenu {
	private ManualMenu() {}

	public static void open(PlayerMenu menu) {
		if (menu.canReadManual(false) && ManCommand.hasHomePage()) {
			menu.execute(GuiCommand.MANUAL_COMMAND);
		} else {
			menu.unavailable();
		}
	}

	public static void show(PlayerMenu menu, String shownEntry, List<Component> lines) {
		MenuDialog manual = new MenuDialog(shownEntry.isEmpty() ? Screen.MANUAL.title() : formats.guiManualEntry.format(shownEntry));
		lines.forEach(manual::message);
		if (!shownEntry.isEmpty() && menu.canReadManual(false) && ManCommand.hasHomePage()) {
			menu.show(manual, formats.guiManualHome.format(), () -> open(menu));
		} else {
			menu.show(manual, formats.guiBackToMain.format(), menu::openMain);
		}
	}
}
