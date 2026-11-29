package io.github.cavenightingale.essentials.gui;

import io.github.cavenightingale.essentials.commands.TpaCommand;
import io.github.cavenightingale.essentials.utils.Config;
import io.github.cavenightingale.essentials.utils.Config.QuickMenuEntry;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.registry.DynamicRegistrySetupCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DialogTags;
import net.minecraft.tags.TagNetworkSerialization;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

public final class QuickMenu {
	private static final ResourceKey<Dialog> MAIN = key("gui_main");
	private static final ResourceKey<Dialog> WITH_TPASK = key("gui_main_with_tpask");
	private QuickMenu() {}

	public static void register() {
		DynamicRegistrySetupCallback.EVENT.register(view -> view.getOptional(Registries.DIALOG).ifPresent(QuickMenu::registerDialogs));
		ServerPlayConnectionEvents.JOIN.register((connection, sender, server) -> {
			if (TpaCommand.hasIncoming(connection.player.getUUID())) {
				refresh(connection.player);
			}
		});
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
			if (success) {
				server.getPlayerList().getPlayers().stream()
						.filter(player -> TpaCommand.hasIncoming(player.getUUID())).forEach(QuickMenu::refresh);
			}
		});
	}

	public static boolean isMainDialog(Holder<Dialog> dialog) {
		return dialog.is(MAIN) || dialog.is(WITH_TPASK);
	}

	private static void registerDialogs(Registry<Dialog> registry) {
		List<QuickMenuEntry> main = Config.config.quickMenu;
		if (main == null) {
			main = defaultEntries();
		}
		List<QuickMenuEntry> withTpask = Config.config.quickMenuWithTpask;
		if (withTpask == null) {
			withTpask = new ArrayList<>();
			withTpask.add(new QuickMenuEntry(formats.guiQuickAcceptRequest.formatAsString(), "/tpaccept"));
			withTpask.add(new QuickMenuEntry(formats.guiQuickDenyRequest.formatAsString(), "/tpdeny"));
			withTpask.addAll(main);
		}
		Registry.register(registry, MAIN, build(main));
		Registry.register(registry, WITH_TPASK, build(withTpask));
	}

	private static List<QuickMenuEntry> defaultEntries() {
		return List.of(
				new QuickMenuEntry(formats.guiLocations.formatAsString(), "/serveressentials gui open locations"),
				new QuickMenuEntry(formats.guiTransfers.formatAsString(), "/serveressentials gui open transfers"),
				new QuickMenuEntry(formats.guiInventories.formatAsString(), "/serveressentials gui open inventories"),
				new QuickMenuEntry(formats.guiUtilities.formatAsString(), "/serveressentials gui open utilities"),
				new QuickMenuEntry(formats.guiManual.formatAsString(), "/serveressentials gui open manual"));
	}

	private static Dialog build(List<QuickMenuEntry> entries) {
		MenuDialog page = new MenuDialog(MenuDialog.Screen.MAIN);
		for (QuickMenuEntry entry : entries) {
			if (entry != null && entry.label() != null && !entry.label().isBlank() && entry.command() != null) {
				String command = Commands.trimOptionalPrefix(entry.command().strip()).strip();
				if (!command.isEmpty()) {
					page.commandButton(Component.literal(entry.label()), "/" + command);
				}
			}
		}
		if (!page.hasButtons()) {
			page.message(formats.guiNoActions.format());
		}
		return page.build(DialogAction.CLOSE);
	}

	public static void refresh(ServerPlayer player) {
		Registry<Dialog> registry = player.registryAccess().lookupOrThrow(Registries.DIALOG);
		var quickActions = registry.get(DialogTags.QUICK_ACTIONS);
		if (quickActions.isEmpty() || quickActions.get().stream().noneMatch(QuickMenu::isMainDialog)) {
			return;
		}
		ResourceKey<Dialog> selected = TpaCommand.hasIncoming(player.getUUID()) ? WITH_TPASK : MAIN;
		Holder<Dialog> replacement = registry.getOrThrow(selected);
		FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			var tags = registry.getTags().toList();
			buffer.writeVarInt(tags.size());
			for (var tag : tags) {
				buffer.writeIdentifier(tag.key().location());
				var entries = tag.stream();
				if (tag.key().equals(DialogTags.QUICK_ACTIONS)) {
					entries = entries.map(holder -> isMainDialog(holder) ? replacement : holder).distinct();
				}
				buffer.writeVarIntArray(entries.map(Holder::value).mapToInt(registry::getId).toArray());
			}
			player.connection.send(new ClientboundUpdateTagsPacket(Map.of(Registries.DIALOG, TagNetworkSerialization.NetworkPayload.read(buffer))));
		} finally {
			buffer.release();
		}
	}

	private static ResourceKey<Dialog> key(String path) {
		return ResourceKey.create(Registries.DIALOG, Identifier.fromNamespaceAndPath("serveressentials", path));
	}
}
