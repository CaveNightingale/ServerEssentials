package io.github.cavenightingale.essentials.gui;

import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.cavenightingale.essentials.gui.MenuDialog.Screen;
import io.github.cavenightingale.essentials.inventory.ServerInventories;
import net.minecraft.network.chat.Component;

import java.util.List;

import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

public final class InventoryMenu {
	private final PlayerMenu menu;

	public InventoryMenu(PlayerMenu menu) {
		this.menu = menu;
	}

	public void addEntry(MenuDialog main) {
		if (!availableServers().isEmpty()) {
			main.button(formats.guiInventories.format(), this::open);
		}
	}

	public void open() {
		List<String> servers = availableServers();
		if (servers.size() == 1) {
			openInventory(servers.getFirst());
		} else {
			showServers(0, servers);
		}
	}

	private List<String> availableServers() {
		return menu.canUse("serverinventory", "server") ? ServerInventories.inventoryPeers() : List.of();
	}

	private void showServers(int index, List<String> servers) {
		if (servers.isEmpty()) {
			menu.unavailable();
			menu.openMain();
			return;
		}
		MenuDialog page = new MenuDialog(Screen.INVENTORIES);
		int current = MenuDialog.pageIndex(index, servers.size());
		for (String server : MenuDialog.pageEntries(servers, current)) {
			page.button(Component.literal(server), () -> selectServer(server, current));
		}
		page.pagination(current, servers.size(), next -> showServers(next, availableServers()));
		menu.show(page, formats.guiBackToMain.format(), menu::openMain);
	}

	private void selectServer(String server, int index) {
		List<String> servers = availableServers();
		if (servers.contains(server)) {
			openInventory(server);
		} else {
			showServers(index, servers);
		}
	}

	private void openInventory(String server) {
		String argument = server.isEmpty() ? "\"\"" : StringArgumentType.escapeIfRequired(server);
		menu.close();
		menu.execute("serverinventory " + argument);
	}
}
