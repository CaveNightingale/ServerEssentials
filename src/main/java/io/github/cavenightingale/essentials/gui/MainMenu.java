package io.github.cavenightingale.essentials.gui;

import io.github.cavenightingale.essentials.commands.ManCommand;
import io.github.cavenightingale.essentials.gui.MenuDialog.Screen;

import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

public final class MainMenu {
	private final PlayerMenu menu;
	private final LocationMenu locations;
	private final TeleportMenu teleports;
	private final InventoryMenu inventories;

	public MainMenu(PlayerMenu menu, LocationMenu locations, TeleportMenu teleports, InventoryMenu inventories) {
		this.menu = menu;
		this.locations = locations;
		this.teleports = teleports;
		this.inventories = inventories;
	}

	public void open() {
		MenuDialog home = new MenuDialog(Screen.MAIN);
		teleports.addIncomingRequests(home, this::open);
		if (menu.canUse("home") || menu.canUse("warp", "name")
				|| menu.canUse("sethome", "name") || menu.canUse("delhome", "name")) {
			home.button(formats.guiLocations.format(), () -> locations.open(0));
		}
		if (menu.canUse("tpa", "target") || menu.canUse("tpahere", "target")
				|| menu.canUse("tpaccept") || menu.canUse("tpdeny") || menu.canUse("tpcancel")) {
			home.button(formats.guiTransfers.format(), () -> teleports.open(0));
		}
		inventories.addEntry(home);
		if (menu.canUse("hat") || menu.canUse("fly") || menu.canUse("afk") || menu.canUse("ping") || menu.canUse("sit")) {
			home.button(formats.guiUtilities.format(), this::utilities);
		}
		if (menu.canReadManual(false) && ManCommand.hasHomePage()) {
			home.button(formats.guiManual.format(), () -> ManualMenu.open(menu));
		}
		if (!home.hasButtons()) {
			home.message(formats.guiNoActions.format());
		}
		menu.show(home);
	}

	public void utilities() {
		MenuDialog utilities = new MenuDialog(Screen.UTILITIES);
		menu.commandButton(utilities, formats.guiHat.format(), "hat");
		menu.commandButton(utilities, formats.guiFly.format(), "fly");
		menu.commandButton(utilities, formats.guiAfk.format(), "afk");
		menu.commandButton(utilities, formats.guiPing.format(), "ping");
		menu.commandButton(utilities, formats.guiSit.format(), "sit");
		menu.show(utilities, formats.guiBackToMain.format(), this::open);
	}
}
