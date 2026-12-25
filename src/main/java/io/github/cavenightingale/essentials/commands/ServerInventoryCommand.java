package io.github.cavenightingale.essentials.commands;

import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.github.cavenightingale.essentials.inventory.ServerInventories;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

public final class ServerInventoryCommand {
	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		LiteralCommandNode<CommandSourceStack> command = dispatcher.register(Commands.literal("serverinventory")
				.then(Commands.argument("server", StringArgument.string())
						.suggests(SuggestionProviders.serverOnly((server, context, builder) -> SuggestionContext.suggest(
								ServerInventories.inventoryPeers().stream()
										.map(StringArgumentType::escapeIfRequired), builder)))
						.executes(context -> {
							ServerInventories inventories = ServerInventories.get(context.getSource().getServer());
							return inventories == null ? 0 : inventories.open(context.getSource().getPlayerOrException(),
									StringArgumentType.getString(context, "server"));
						})));
		dispatcher.register(Commands.literal("serverinv").requires(PermissionPredicates.custom(context -> {
			CommandSourceStack source = context.get(PermissionContext.COMMAND_SOURCE_STACK);
			return source != null && command.canUse(source);
		}, false)).redirect(command));
	}
}
