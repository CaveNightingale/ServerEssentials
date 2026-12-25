package io.github.cavenightingale.essentials.gui;

import com.mojang.brigadier.tree.CommandNode;
import io.github.cavenightingale.essentials.EssentialsCommands;
import io.github.cavenightingale.essentials.commands.ManCommand;
import io.github.cavenightingale.essentials.commands.TpaCommand;
import io.github.cavenightingale.essentials.compat.FloodgateSupport;
import io.github.cavenightingale.essentials.gui.MenuDialog.Screen;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundClearDialogPacket;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

public final class PlayerMenu {
	public interface Connection {
		public PlayerMenu serveressentials_getMenu();
		public void serveressentials_setMenu(PlayerMenu menu);
	}

	private final ServerPlayer player;
	private final boolean bedrock;
	private final LocationMenu locations;
	private final TeleportMenu teleports;
	private final InventoryMenu inventories;
	private final MainMenu main;
	private final TaskMenu tasks;
	private MenuDialog page;
	private Dialog dialog;
	private long manualRequest;
	private long renderedPage;

	private PlayerMenu(ServerPlayer player) {
		this.player = player;
		this.bedrock = FloodgateSupport.isBedrock(player.getUUID());
		this.locations = new LocationMenu(this, player);
		this.teleports = new TeleportMenu(this, player);
		this.inventories = new InventoryMenu(this);
		this.main = new MainMenu(this, locations, teleports, inventories);
		this.tasks = new TaskMenu(this, player);
	}

	public static boolean openRegistered(ServerPlayer player, Holder<Dialog> dialog) {
		if (!QuickMenu.isMainDialog(dialog)) {
			return false;
		}
		openScreen(player, Screen.MAIN);
		return true;
	}

	public static int openScreen(ServerPlayer player, Screen screen) {
		PlayerMenu menu = new PlayerMenu(player);
		if (!menu.canOpen()) {
			menu.unavailable();
			return 0;
		}
		menu.connection().serveressentials_setMenu(menu);
		switch (screen) {
			case MAIN -> menu.openMain();
			case LOCATIONS -> menu.locations.open(0);
			case SET_HOME -> menu.locations.setHome(0);
			case DELETE_HOME, CONFIRM_DELETE_HOME -> menu.locations.deleteHomes(0, 0);
			case TRANSFERS, TRANSFER_TARGET -> menu.teleports.open(0);
			case INVENTORIES -> menu.inventories.open();
			case SERVERS -> menu.main.servers(0);
			case TASKS -> menu.openTasks();
			case UTILITIES -> menu.main.utilities();
			case MANUAL -> {
				if (!menu.bedrock) {
					menu.openMain();
				}
				ManualMenu.open(menu);
			}
		}
		return 1;
	}

	public static int openQuick(ServerPlayer player) {
		PlayerMenu menu = new PlayerMenu(player);
		if (!menu.bedrock || !menu.canUse("serveressentials", "gui", "quick")) {
			return 0;
		}
		menu.connection().serveressentials_setMenu(menu);
		menu.show(QuickMenu.buildPage(TpaCommand.hasIncoming(player.getUUID())));
		return 1;
	}

	public static int openManual(ServerPlayer player, @Nullable String entry) {
		PlayerMenu menu = active(player);
		if (menu == null) {
			menu = new PlayerMenu(player);
		}
		if (!menu.canReadManual(entry != null)) {
			menu.unavailable();
			menu.restoreBedrockManual();
			return 0;
		}
		if (menu.page == null) {
			menu.connection().serveressentials_setMenu(menu);
			if (!menu.bedrock) {
				menu.openMain();
			}
		}
		return ManCommand.openInMenu(entry, player.createCommandSourceStack(), menu);
	}

	public boolean isBedrock() {
		return bedrock;
	}

	public void restoreBedrockManual() {
		if (bedrock && active(player) == this && canOpen()) {
			if (page == null) {
				openMain();
			} else {
				show(page);
			}
		}
	}

	public void showCopyableText(Component title, Component label, String value, Runnable back) {
		MenuDialog copy = new MenuDialog(title);
		copy.input("value", label, Math.max(1, value.length()), value);
		copy.footerButton(formats.guiBackToMain.format(), back);
		show(copy, formats.guiBackToMain.format(), back);
	}

	public boolean click(String token, int button, CompoundTag form) {
		if (!canOpen()) {
			close();
			unavailable();
			return false;
		}
		return !bedrock && page != null && page.click(token, button, form);
	}

	public static PlayerMenu active(ServerPlayer player) {
		PlayerMenu menu = ((Connection) player.connection).serveressentials_getMenu();
		return menu != null && menu.player == player ? menu : null;
	}

	public boolean owns(Dialog candidate) {
		return dialog == candidate;
	}

	private Connection connection() {
		return (Connection) player.connection;
	}

	public void close() {
		connection().serveressentials_setMenu(null);
		if (!bedrock) {
			player.connection.send(ClientboundClearDialogPacket.INSTANCE);
		}
	}

	private boolean canOpen() {
		return canUse("serveressentials", "gui");
	}

	public boolean canUse(String... path) {
		CommandSourceStack source = player.createCommandSourceStack();
		CommandNode<CommandSourceStack> node = EssentialsCommands.commandRoot(source.getServer());
		for (String name : path) {
			node = node.getChild(name);
			if (node == null || !node.canUse(source)) {
				return false;
			}
		}
		return true;
	}

	public void execute(String command) {
		CommandSourceStack source = player.createCommandSourceStack();
		source.getServer().getCommands().performPrefixedCommand(source, command);
	}

	public void unavailable() {
		player.createCommandSourceStack().sendFailure(formats.guiUnavailable.format());
	}

	public void commandButton(MenuDialog page, Component label, String command) {
		if (canUse(command)) {
			page.button(label, () -> {
				if (!canUse(command)) {
					unavailable();
					openMain();
					return;
				}
				close();
				execute(command);
			});
		}
	}

	public long beginManualRequest() {
		return ++manualRequest;
	}

	public boolean canShowManual(long request, boolean hasEntry) {
		return active(player) == this && player.connection.isAcceptingMessages()
				&& request == manualRequest && canReadManual(hasEntry);
	}

	public boolean canReadManual(boolean hasEntry) {
		return hasEntry
				? canUse("man", "entry") && canUse("serveressentials", "gui", "man", "entry")
				: canUse("man") && canUse("serveressentials", "gui", "man");
	}

	public void openTasks() {
		tasks.open();
	}

	public void openMain() {
		main.open();
	}

	public void show(MenuDialog page, Component backLabel, Runnable back) {
		page.back(backLabel, back);
		show(page);
	}

	public void show(MenuDialog page) {
		manualRequest++;
		long rendered = ++renderedPage;
		this.page = page;
		if (bedrock) {
			dialog = null;
			var server = player.level().getServer();
			if (!page.sendBedrock(player, response -> server.execute(() -> {
				if (!isShowing(rendered)) {
					return;
				}
				if (!canOpen()) {
					close();
					unavailable();
					return;
				}
				response.run();
			}), () -> server.execute(() -> {
				if (isShowing(rendered)) {
					close();
				}
			}))) {
				close();
				unavailable();
			}
			return;
		}
		dialog = page.build();
		player.openDialog(Holder.direct(dialog));
	}

	private boolean isShowing(long rendered) {
		return active(player) == this && renderedPage == rendered && player.connection.isAcceptingMessages();
	}
}
