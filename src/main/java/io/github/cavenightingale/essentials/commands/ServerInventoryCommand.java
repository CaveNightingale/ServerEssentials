package io.github.cavenightingale.essentials.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.github.cavenightingale.essentials.inventory.ServerInventories;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;

public final class ServerInventoryCommand {
	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		LiteralCommandNode<CommandSourceStack> command = dispatcher.register(Commands.literal("serverinventory")
				.then(Commands.argument("server", StringArgumentType.string())
						.suggests((context, builder) -> SharedSuggestionProvider.suggest(
								ServerInventories.peers().entrySet().stream()
										.filter(entry -> entry.getValue() != null && entry.getValue().inventory() != null)
										.map(entry -> StringArgumentType.escapeIfRequired(entry.getKey())), builder))
						.executes(context -> {
							ServerInventories inventories = ServerInventories.get(context.getSource().getServer());
							return inventories == null ? 0 : inventories.open(context.getSource().getPlayerOrException(),
									StringArgumentType.getString(context, "server"));
						})));
		dispatcher.register(Commands.literal("serverinv").requires(command::canUse).redirect(command));
	}
}
