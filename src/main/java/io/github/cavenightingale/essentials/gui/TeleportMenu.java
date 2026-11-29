package io.github.cavenightingale.essentials.gui;

import io.github.cavenightingale.essentials.commands.TpaCommand;
import io.github.cavenightingale.essentials.gui.MenuDialog.Screen;
import io.github.cavenightingale.essentials.utils.ServerTranslation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

public final class TeleportMenu {
	private final PlayerMenu menu;
	private final ServerPlayer player;

	public TeleportMenu(PlayerMenu menu, ServerPlayer player) {
		this.menu = menu;
		this.player = player;
	}

	public void addIncomingRequests(MenuDialog page, Runnable refresh) {
		List<TpaCommand.TpaRequest> incoming = TpaCommand.incoming(player);
		requestButton(page, formats.guiAcceptRequests, "tpaccept", incoming, false, refresh);
		requestButton(page, formats.guiDenyRequests, "tpdeny", incoming, false, refresh);
	}

	public void open(int index) {
		MenuDialog transfers = new MenuDialog(Screen.TRANSFERS);
		addIncomingRequests(transfers, () -> open(index));
		requestButton(transfers, formats.guiCancelRequests, "tpcancel", TpaCommand.outgoing(player), true, () -> open(index));

		if (menu.canUse("tpa", "target") || menu.canUse("tpahere", "target")) {
			List<ServerPlayer> players = player.level().getServer().getPlayerList().getPlayers().stream()
					.filter(target -> target != player)
					.sorted(Comparator.comparing(target -> target.getGameProfile().name(), String.CASE_INSENSITIVE_ORDER))
					.toList();
			int current = MenuDialog.pageIndex(index, players.size());
			for (ServerPlayer target : MenuDialog.pageEntries(players, current)) {
				transfers.button(Component.literal(target.getGameProfile().name()),
						() -> transferTarget(target.getUUID(), target.getGameProfile().name(), current));
			}
			transfers.pagination(current, players.size(), this::open);
			if (players.isEmpty()) {
				transfers.message(formats.guiNoOtherPlayers.format());
			}
		} else if (!transfers.hasButtons()) {
			transfers.message(formats.guiNoRequests.format());
		}
		menu.show(transfers, formats.guiBackToMain.format(), menu::openMain);
	}

	private void transferTarget(UUID target, String name, int index) {
		MenuDialog actions = new MenuDialog(formats.guiTransferTarget.format(name));
		if (menu.canUse("tpa", "target")) {
			actions.button(formats.guiRequestTeleport.format(), () -> request(target, false, index));
		}
		if (menu.canUse("tpahere", "target")) {
			actions.button(formats.guiInviteTeleport.format(), () -> request(target, true, index));
		}
		menu.show(actions, formats.guiBackToPlayers.format(), () -> open(index));
	}

	private void request(UUID target, boolean reverse, int index) {
		ServerPlayer recipient = player.level().getServer().getPlayerList().getPlayer(target);
		if (recipient != null && menu.canUse(reverse ? "tpahere" : "tpa", "target")) {
			menu.close();
			TpaCommand.requestTeleport(player, recipient, reverse);
		} else {
			menu.unavailable();
			open(index);
		}
	}

	private void requestButton(MenuDialog page, ServerTranslation.Node label, String command, List<TpaCommand.TpaRequest> requests,
			boolean outgoing, Runnable refresh) {
		if (requests.isEmpty() || !menu.canUse(command)) {
			return;
		}
		page.button(label.format(requests.size()), () -> {
			List<TpaCommand.TpaRequest> current = outgoing ? TpaCommand.outgoing(player) : TpaCommand.incoming(player);
			long expiry = System.currentTimeMillis() - TpaCommand.REQUEST_TIMEOUT_MS;
			if (!menu.canUse(command) || !current.equals(requests) || current.stream().anyMatch(request -> request.time() < expiry)) {
				menu.unavailable();
				refresh.run();
			} else {
				menu.close();
				menu.execute(command);
			}
		});
	}
}
