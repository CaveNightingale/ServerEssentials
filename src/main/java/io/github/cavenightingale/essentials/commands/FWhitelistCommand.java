package io.github.cavenightingale.essentials.commands;

import net.minecraft.commands.arguments.StringArgument;

import java.util.concurrent.CompletionException;
import java.util.function.BiConsumer;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;

import io.github.cavenightingale.essentials.Essentials;
import io.github.cavenightingale.essentials.utils.BedrockProfileResolver;
import io.github.cavenightingale.essentials.utils.Config;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.UserWhiteList;
import net.minecraft.server.players.UserWhiteListEntry;

import static io.github.cavenightingale.essentials.utils.CommandPredicates.opLevel;
import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

public class FWhitelistCommand {
	private static final BedrockProfileResolver RESOLVER = new BedrockProfileResolver();

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("fwhitelist")
				.requires(opLevel(3))
				.then(Commands.literal("add").then(Commands.argument("player", StringArgument.greedyString())
						.executes(ctx -> execute(ctx, FWhitelistCommand::add))))
				.then(Commands.literal("remove").then(Commands.argument("player", StringArgument.greedyString())
						.executes(ctx -> execute(ctx, FWhitelistCommand::remove)))));
	}

	private static int execute(CommandContext<CommandSourceStack> ctx,
			BiConsumer<CommandSourceStack, NameAndId> action) {
		CommandSourceStack source = ctx.getSource();
		Config config = Config.config;
		String identifier = StringArgumentType.getString(ctx, "player");
		try {
			var future = RESOLVER.resolve(identifier, config.fwhitelistUsernamePrefix);
			source.sendSuccess(() -> formats.fwhitelistResolving.format(identifier), false);
			future.whenComplete((profile, error) -> source.getServer().execute(() -> {
				if (error != null) {
					Throwable cause = error instanceof CompletionException ? error.getCause() : error;
					if (cause instanceof BedrockProfileResolver.PlayerNotFoundException) {
						source.sendFailure(formats.fwhitelistNotFound.format(identifier));
					} else {
						Essentials.LOGGER.error("Cannot resolve Bedrock player {}", identifier, cause);
						source.sendFailure(formats.fwhitelistApiFailed.format());
					}
				} else {
					action.accept(source, profile);
				}
			}));
		} catch (IllegalArgumentException ex) {
			Essentials.LOGGER.warn("Invalid fwhitelist configuration: {}", ex.getMessage());
			source.sendFailure(formats.fwhitelistInvalidConfig.format());
			return 0;
		}
		return 1;
	}

	private static void add(CommandSourceStack source, NameAndId profile) {
		UserWhiteList whitelist = source.getServer().getPlayerList().getWhiteList();
		if (whitelist.isWhiteListed(profile)) {
			source.sendFailure(formats.fwhitelistAlreadyAdded.format(profile.name()));
			return;
		}
		whitelist.add(new UserWhiteListEntry(profile));
		source.sendSuccess(() -> formats.fwhitelistAdded.format(profile.name(), profile.id()), true);
	}

	private static void remove(CommandSourceStack source, NameAndId profile) {
		UserWhiteList whitelist = source.getServer().getPlayerList().getWhiteList();
		if (!whitelist.remove(profile)) {
			source.sendFailure(formats.fwhitelistNotWhitelisted.format(profile.name()));
			return;
		}
		source.getServer().kickUnlistedPlayers();
		source.sendSuccess(() -> formats.fwhitelistRemoved.format(profile.name(), profile.id()), true);
	}
}
