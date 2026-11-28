package io.github.cavenightingale.essentials.inventory;

import java.util.List;
import java.util.Map;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.cavenightingale.essentials.rcon.BetterRconPear.InventoryRules;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.commands.arguments.item.ItemInput;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

public record InventoryAppearance(Component title, Map<Integer, ItemStack> decorations, ItemStack unknownItem) {
	public static InventoryAppearance create(String server, InventoryRules settings, CommandBuildContext context) throws CommandSyntaxException {
		ItemArgument argument = ItemArgument.item(context);
		return new InventoryAppearance(
				Component.literal(settings.title() == null ? "Inventory " + server : settings.title()),
				Map.of(
						0, item(argument, settings.left(), Items.BLACK_STAINED_GLASS_PANE, "Armor", List.of()),
						5, item(argument, settings.middleLeft(), Items.BLACK_STAINED_GLASS_PANE, "Items allowed to take", settings.out()),
						6, item(argument, settings.middleRight(), Items.BLACK_STAINED_GLASS_PANE, "Items allowed to put", settings.in()),
						8, item(argument, settings.right(), Items.BLACK_STAINED_GLASS_PANE, "Offhand", List.of())),
				item(argument, settings.unknownItem(), Items.BARRIER, "Unknown item from " + server,
						List.of("This server does not recognize this item or its components.", "This slot is locked.")));
	}

	private static ItemStack item(ItemArgument argument, String configured, Item defaultItem, String name, List<String> lore) throws CommandSyntaxException {
		if (configured != null) {
			StringReader reader = new StringReader(configured.strip());
			ItemInput item = argument.parse(reader);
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
