package io.github.cavenightingale.essentials.commands;

import io.github.cavenightingale.essentials.utils.CommandSources;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionProviders;

import java.util.concurrent.CompletableFuture;

import org.jetbrains.annotations.Nullable;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;

import static io.github.cavenightingale.essentials.utils.CommandPredicates.opLevel;
import io.github.cavenightingale.essentials.utils.PlayerData;
import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;
import io.github.cavenightingale.essentials.utils.Warps;
import it.unimi.dsi.fastutil.floats.FloatFloatImmutablePair;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

public class HomeCommand {

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {

		dispatcher.register(Commands.literal("home").requires(opLevel(1)).executes(ctx -> home(ctx.getSource(), "spawn"))
				.then(Commands.argument("name", StringArgument.string()).suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> suggestWarps(ctx, builder))).executes(ctx -> home(ctx.getSource(), StringArgumentType.getString(ctx, "name")))));

		dispatcher.register(Commands.literal("back").requires(opLevel(0)).executes(ctx -> home(ctx.getSource(), "back")));

		dispatcher.register(Commands.literal("sethome").requires(opLevel(1))
				.then(Commands.argument("name", StringArgument.string()).executes(ctx -> setHome(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "name"), ctx.getSource(), null))
						.then(Commands.argument("description", StringArgument.string()).executes(ctx -> setHome(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "name"), ctx.getSource(), StringArgumentType.getString(ctx, "description"))))));

		dispatcher.register(Commands.literal("delhome").requires(opLevel(1)).then(Commands.argument("name", StringArgument.string()).executes(ctx -> delHome(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "name"), ctx.getSource()))));
	}

	public static int home(CommandSourceStack src, String name) throws CommandSyntaxException {
		ServerPlayer entity = src.getPlayerOrException();
		Warps.Warp warp = PlayerData.get(entity).getSavable().homes.get(name);
		if(warp == null) {
			src.sendFailure(formats.warpNotFound.format());
			return 0;
		} else {
			warp.teleport(entity);
			return 1;
		}
	}

	// if source == null, no feedback is sent, used else where
	public static int setHome(ServerPlayer entity, String name, @Nullable CommandSourceStack source, @Nullable String desc) {
		Warps.Warp warp = new Warps.Warp(name, entity.level().dimension().identifier(), entity.position(), new FloatFloatImmutablePair(entity.getYRot(), entity.getXRot()), desc);
		PlayerData.get(entity).getSavable().homes.put(warp.name(), warp);
		if(source != null)
			source.sendSuccess(() -> formats.warpSetted.format(warp.name()), false);
		return 1;
	}

	public static int delHome(ServerPlayer entity, String name, @Nullable CommandSourceStack source) {
		Warps.Warp warp = PlayerData.get(entity).getSavable().homes.get(name);
		if(warp == null) {
			if(source != null)
				source.sendFailure(formats.warpNotFound.format());
			return 0;
		} else {
			PlayerData.get(entity).getSavable().homes.remove(warp.name());
			if(source != null)
				source.sendSuccess(() -> formats.warpDeleted.format(warp.name()), false);
			return 1;
		}
	}

	public static CompletableFuture<Suggestions> suggestWarps(final CommandContext<?> context, final SuggestionsBuilder builder) throws CommandSyntaxException {
		CommandSourceStack source = CommandSources.of(context.getSource());
		if (source == null) {
			return builder.buildFuture();
		}
		for(Warps.Warp warp : PlayerData.get(source.getPlayerOrException()).getSavable().homes.values()) {
			MutableComponent text = formats.warpLocation.format(warp.world().toString(), BlockPos.containing(warp.loc()).toShortString()).withStyle(ChatFormatting.GRAY);
			if(warp.description() != null)
				text.append(Component.literal("  " + warp.description()).withStyle(ChatFormatting.AQUA));
			builder.suggest("'" + warp.name() + "'", text);
		}
		return builder.buildFuture();
	}
}
