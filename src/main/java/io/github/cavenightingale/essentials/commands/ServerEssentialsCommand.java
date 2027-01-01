package io.github.cavenightingale.essentials.commands;

import net.minecraft.commands.arguments.IntegerArgument;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;

import com.google.gson.JsonIOException;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.github.cavenightingale.essentials.Essentials;
import io.github.cavenightingale.essentials.EssentialsCommands;
import io.github.cavenightingale.essentials.chat.CrossServerChat;
import io.github.cavenightingale.essentials.misc.CommandSourceWithOutput;
import io.github.cavenightingale.essentials.misc.Skull;
import io.github.cavenightingale.essentials.rcon.BetterRconCommandSource;
import io.github.cavenightingale.essentials.rcon.BetterRconReturnModifier;
import io.github.cavenightingale.essentials.utils.Config;
import io.github.cavenightingale.essentials.utils.ServerTranslation;
import io.github.cavenightingale.essentials.utils.Updater;
import io.github.cavenightingale.essentials.utils.Warps;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;

import java.io.IOException;
import java.nio.file.Path;

import static io.github.cavenightingale.essentials.rcon.BetterRconReturnModifier.WITH_RETURN;
import static io.github.cavenightingale.essentials.rcon.BetterRconReturnModifier.WITH_RETURN_AND_JSON;
import static io.github.cavenightingale.essentials.utils.CommandPredicates.opLevel;
import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

public class ServerEssentialsCommand {
	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		var root = Commands.literal("serveressentials")
				.then(EssPermCommand.build())
				.then(betterRcon(dispatcher, WITH_RETURN, false))
				.then(betterRcon(dispatcher, WITH_RETURN_AND_JSON, true))
				.then(RunOnCommand.build())
				.then(Commands.literal("config").requires(opLevel(4)).executes(ctx -> exportConfig(ctx.getSource())))
				.then(Commands.literal("update").requires(opLevel(4)).executes(ctx -> {
					Updater.tryUpdateHome(ctx.getSource().getServer());
					Updater.tryUpdateTranslation();
					Updater.tryUpdateWarp();
					Updater.tryUpdateConfig();
					EssentialsCommands.resendCommandTree(ctx.getSource().getServer());
					ctx.getSource().sendSuccess(() -> formats.sessUpdated.format(), true);
					return 1;
				}))
				.then(Commands.literal("reload").requires(opLevel(4)).executes(ctx -> {
					formats = Config.load(ServerTranslation.class, "translation");
					Config.reload();
					CrossServerChat.reload();
					Warps.warps = Config.load(Warps.class, "warps");
					EssentialsCommands.resendCommandTree(ctx.getSource().getServer());
					ctx.getSource().sendSuccess(() -> formats.sessReloaded.format(), true);
					return 1;
				}))
				.then(Commands.literal("view-distance").requires(opLevel(4)).executes(ctx -> {
					int distance = ctx.getSource().getServer().getPlayerList().getViewDistance();
					ctx.getSource().sendSuccess(() -> formats.sessViewDistance.format(distance), false);
					return distance;
				}).then(Commands.argument("distance", IntegerArgument.integer(4, 32)).requires(opLevel(3)).executes(ctx -> {
					int distance = IntegerArgumentType.getInteger(ctx, "distance");
					ctx.getSource().getServer().getPlayerList().setViewDistance(distance);
					ctx.getSource().sendSuccess(() -> formats.sessViewDistanceUpdated.format(distance), true);
					return 1;
				})))
				.then(Commands.literal("skull").requires(opLevel(4)).then(Commands.argument("profile", GameProfileArgument.gameProfile()).executes(ctx -> {
					Skull.give(GameProfileArgument.getGameProfiles(ctx, "profile").stream()
							.map(id -> new com.mojang.authlib.GameProfile(id.id(), id.name()))
							.toList(), ctx.getSource().getPlayerOrException(), ctx.getSource());
					return 1;
				})));
		if (Config.config.guiEnabled) {
			root.then(GuiCommand.build());
		}
		dispatcher.register(root);
	}

	private static int exportConfig(CommandSourceStack source) {
		try {
			Path path = Config.exportCurrent();
			source.sendSuccess(() -> formats.sessConfigExported.format(path), false);
			return 1;
		} catch (IOException | JsonIOException ex) {
			Essentials.LOGGER.error("Could not export the current configuration", ex);
			source.sendFailure(formats.sessConfigExportFailed.format());
			return 0;
		}
	}

	private static LiteralArgumentBuilder<CommandSourceStack> betterRcon(CommandDispatcher<CommandSourceStack> dispatcher, String name, boolean json) {
		return Commands.literal(name).requires(PermissionPredicates.custom(context -> {
			CommandSourceStack source = context.get(PermissionContext.COMMAND_SOURCE_STACK);
			return source != null && opLevel(4).test(source)
					&& ((CommandSourceWithOutput) source).serveressentials_getOutput() instanceof BetterRconCommandSource;
		}, false)).forward(dispatcher.getRoot(), new BetterRconReturnModifier(json), false);
	}
}
