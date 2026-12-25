package io.github.cavenightingale.essentials.commands;

import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.cavenightingale.essentials.gui.MenuDialog.Screen;
import io.github.cavenightingale.essentials.gui.PlayerMenu;
import io.github.cavenightingale.essentials.utils.Config;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.CompoundTagArgument;
import net.minecraft.nbt.CompoundTag;

public final class GuiCommand {
	public static final String MANUAL_COMMAND = "/serveressentials gui man";

	public static LiteralArgumentBuilder<CommandSourceStack> build() {
		LiteralArgumentBuilder<CommandSourceStack> open = Commands.literal("open");
		for (Screen screen : Screen.values()) {
			if (screen == Screen.TASKS && !Config.config.taskEnabled) {
				continue;
			}
			open.then(Commands.literal(screen.commandName())
					.executes(ctx -> PlayerMenu.openScreen(ctx.getSource().getPlayerOrException(), screen)));
		}
		// Vanilla tests requirements with a source that has no entity when syncing command permissions.
		// Require a player in the handlers so run_command can use this path without a confirmation.
		return Commands.literal("gui")
				.executes(ctx -> PlayerMenu.openScreen(ctx.getSource().getPlayerOrException(), Screen.MAIN))
				.then(open)
				.then(Commands.literal("quick")
						.executes(ctx -> PlayerMenu.openQuick(ctx.getSource().getPlayerOrException())))
				.then(Commands.literal("man")
						.executes(ctx -> PlayerMenu.openManual(ctx.getSource().getPlayerOrException(), null))
						.then(ManCommand.entryArgument().executes(ctx -> PlayerMenu.openManual(ctx.getSource().getPlayerOrException(),
								StringArgumentType.getString(ctx, "entry")))))
				.then(Commands.literal("action")
						.then(Commands.argument("page", StringArgument.word())
								.then(Commands.argument("button", IntegerArgument.integer(0))
										.executes(ctx -> click(ctx, new CompoundTag()))
										.then(Commands.argument("form", CompoundTagArgument.compoundTag())
												.executes(ctx -> click(ctx, CompoundTagArgument.getCompoundTag(ctx, "form")))))));
	}

	private static int click(CommandContext<CommandSourceStack> context, CompoundTag form) throws CommandSyntaxException {
		PlayerMenu menu = PlayerMenu.active(context.getSource().getPlayerOrException());
		if (menu == null) {
			return 0;
		}
		String page = StringArgumentType.getString(context, "page");
		int button = IntegerArgumentType.getInteger(context, "button");
		return menu.click(page, button, form) ? 1 : 0;
	}
}
