package io.github.cavenightingale.essentials.gui;

import io.github.cavenightingale.essentials.commands.ManCommand;
import io.github.cavenightingale.essentials.gui.MenuDialog.Screen;
import io.github.cavenightingale.essentials.rcon.BetterRconPear;
import io.github.cavenightingale.essentials.tasks.TaskBoard;
import io.github.cavenightingale.essentials.utils.Config;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Objects;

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
		if (menu.canUse(TaskBoard.COMMAND)) {
			home.button(formats.guiTasks.format(), menu::openTasks);
		}
		if (!serverNames().isEmpty()) {
			home.button(formats.guiOtherServers.format(), () -> servers(0));
		}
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

	public void servers(int page) {
		MenuDialog dialog = new MenuDialog(Screen.SERVERS);
		List<String> names = serverNames();
		int current = MenuDialog.pageIndex(page, names.size());
		if (names.isEmpty()) {
			dialog.message(formats.guiNoOtherServers.format());
		}
		for (String name : MenuDialog.pageEntries(names, current)) {
			String command = "/server " + name;
			Component label = Component.literal(name);
			if (menu.isBedrock()) {
				dialog.button(label, () -> menu.showCopyableText(label, formats.guiCopyCommand.format(),
						command, () -> servers(current)));
			} else {
				// The client must send this command so Velocity can intercept it.
				dialog.commandButton(label, command);
			}
		}
		dialog.pagination(current, names.size(), this::servers);
		menu.show(dialog, formats.guiBackToMain.format(), this::open);
	}

	private static List<String> serverNames() {
		if (Config.config.adjacentServers == null) {
			return List.of();
		}
		return Config.config.adjacentServers.values().stream().filter(Objects::nonNull)
				.map(BetterRconPear::velocityName).filter(Objects::nonNull).map(String::strip)
				.filter(name -> !name.isEmpty() && name.codePoints().noneMatch(c -> Character.isWhitespace(c)
						|| Character.isSpaceChar(c) || Character.isISOControl(c) || c == '§'))
				.distinct().sorted(String.CASE_INSENSITIVE_ORDER.thenComparing(String::compareTo)).toList();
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
