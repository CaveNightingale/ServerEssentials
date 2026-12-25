package io.github.cavenightingale.essentials.inventory;

import net.minecraft.commands.ParseContext;
import net.minecraft.commands.arguments.item.ItemArgument;

import java.util.List;
import java.util.Map;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.cavenightingale.essentials.rcon.BetterRconPear.InventoryRules;
import net.minecraft.commands.arguments.item.ItemInput;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

public record InventoryAppearance(Component title, Map<Integer, ItemStack> decorations, ItemStack unknownItem) {
	public static InventoryAppearance create(String server, InventoryRules settings, ServerPlayer player) throws CommandSyntaxException {
		Item pane = BuiltInRegistries.ITEM.getValueOrThrow(
				ResourceKey.create(Registries.ITEM, Identifier.withDefaultNamespace("black_stained_glass_pane")));
		return new InventoryAppearance(
				Component.literal(settings.title() == null ? "Inventory " + server : settings.title()),
				Map.of(
						0, item(player, settings.left(), pane, "Armor", List.of()),
						5, item(player, settings.middleLeft(), pane, "Items allowed to take", settings.out()),
						6, item(player, settings.middleRight(), pane, "Items allowed to put", settings.in()),
						8, item(player, settings.right(), pane, "Offhand", List.of())),
				item(player, settings.unknownItem(), Items.BARRIER, "Unknown item from " + server,
						List.of("This server does not recognize this item or its components.", "This slot is locked.")));
	}

	private static ItemStack item(ServerPlayer player, String configured, Item defaultItem, String name, List<String> lore) throws CommandSyntaxException {
		if (configured != null) {
			StringReader reader = new StringReader(configured.strip());
			ItemInput item = ItemArgument.INSTANCE.parse(reader, ParseContext.of(player));
			if (reader.canRead()) {
				throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument().createWithContext(reader);
			}
			return item.createItemStack(1);
		}
		ItemStack stack = new ItemStack(defaultItem);
		stack.set(DataComponents.CUSTOM_NAME, Component.literal(name).withStyle(style -> style.withItalic(false)));
		if (lore != null && !lore.isEmpty()) {
			stack.set(DataComponents.LORE, new ItemLore(lore.stream().<Component>map(Component::literal).toList()));
		}
		return stack;
	}
}
