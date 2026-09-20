package io.github.cavenightingale.essentials.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import io.github.cavenightingale.essentials.EssentialsCommands;
import io.github.cavenightingale.essentials.misc.Skull;
import io.github.cavenightingale.essentials.utils.Config;
import io.github.cavenightingale.essentials.utils.ServerTranslation;
import io.github.cavenightingale.essentials.utils.Updater;
import io.github.cavenightingale.essentials.utils.Warps;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;

import static io.github.cavenightingale.essentials.utils.CommandPredicates.opLevel;
import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

public class ServerEssentialsCommand {
	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("serveressentials").requires(opLevel(4))
				.then(Commands.literal("update").executes(ctx -> {
					Updater.tryUpdateHome(ctx.getSource().getServer());
					Updater.tryUpdateTranslation();
					Updater.tryUpdateWarp();
					Updater.tryUpdateConfig();
					EssentialsCommands.resendCommandTree(ctx.getSource().getServer());
					ctx.getSource().sendSuccess(() -> formats.sessUpdated.format(), true);
					return 1;
				}))
				.then(Commands.literal("reload").executes(ctx -> {
					formats = Config.load(ServerTranslation.class, "translation");
					Config.config = Config.load(Config.class, "config");
					Warps.warps = Config.load(Warps.class, "warps");
					ctx.getSource().sendSuccess(() -> formats.sessReloaded.format(), true);
					return 1;
				}))
				.then(Commands.literal("view-distance").executes(ctx -> {
					int distance = ctx.getSource().getServer().getPlayerList().getViewDistance();
					ctx.getSource().sendSuccess(() -> formats.sessViewDistance.format(distance), false);
					return distance;
				}).then(Commands.argument("distance", IntegerArgumentType.integer(4, 32)).requires(opLevel(3)).executes(ctx -> {
					int distance = IntegerArgumentType.getInteger(ctx, "distance");
					ctx.getSource().getServer().getPlayerList().setViewDistance(distance);
					ctx.getSource().sendSuccess(() -> formats.sessViewDistanceUpdated.format(distance), true);
					return 1;
				})))
				.then(Commands.literal("skull").then(Commands.argument("profile", GameProfileArgument.gameProfile()).executes(ctx -> {
					Skull.give(GameProfileArgument.getGameProfiles(ctx, "profile").stream()
							.map(id -> new com.mojang.authlib.GameProfile(id.id(), id.name()))
							.toList(), ctx.getSource().getPlayerOrException(), ctx.getSource());
					return 1;
				}))));
	}
}
