package io.github.cavenightingale.essentials.commands;

import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionProviders;

import java.util.concurrent.CompletableFuture;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;

import static io.github.cavenightingale.essentials.utils.CommandPredicates.opLevel;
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

public class WarpCommand {
	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("warp").requires(opLevel(0)).then(Commands.argument("name", StringArgument.string()).suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> suggestWarps(ctx, builder))).executes(ctx -> {
			Warps.Warp warp = Warps.warps.get(StringArgumentType.getString(ctx, "name"));
			ServerPlayer entity = ctx.getSource().getPlayerOrException();
			if(warp == null) {
				ctx.getSource().sendFailure(formats.warpNotFound.format());
				return 0;
			} else {
				warp.teleport(entity);
			}
			return 1;
		})));
		dispatcher.register(Commands.literal("setwarp").requires(opLevel(2)).then(Commands.argument("name", StringArgument.string()).executes(ctx -> setWarp(ctx, null))
				.then(Commands.argument("description", StringArgument.string()).executes(ctx -> setWarp(ctx, StringArgumentType.getString(ctx, "description"))))));
		dispatcher.register(Commands.literal("delwarp").requires(opLevel(2)).then(Commands.argument("name", StringArgument.string()).suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> suggestWarps(ctx, builder))).executes(ctx -> {
			Warps.Warp warp = Warps.warps.get(StringArgumentType.getString(ctx, "name"));
			if(warp == null) {
				ctx.getSource().sendFailure(formats.warpNotFound.format());
				return 0;
			} else {
				Warps.warps.remove(warp.name());
				Warps.save();
				ctx.getSource().sendSuccess(() -> formats.warpDeleted.format(warp.name()), true);
			}
			return 1;
		})));
	}

	static int setWarp(CommandContext<CommandSourceStack> ctx, String desc) throws CommandSyntaxException {
		ServerPlayer entity = ctx.getSource().getPlayerOrException();
		Warps.Warp warp = new Warps.Warp(StringArgumentType.getString(ctx, "name"), entity.level().dimension().identifier(), entity.position(), new FloatFloatImmutablePair(entity.getYRot(), entity.getXRot()), desc);
		Warps.warps.put(warp.name(), warp);
		Warps.save();
		ctx.getSource().sendSuccess(() -> formats.warpSetted.format(warp.name()), true);
		return 1;
	}

	public static CompletableFuture<Suggestions> suggestWarps(final CommandContext<?> context, final SuggestionsBuilder builder) {
		for(Warps.Warp warp : Warps.warps.values()) {
			MutableComponent text = formats.warpLocation.format(warp.world().toString(), BlockPos.containing(warp.loc()).toShortString()).withStyle(ChatFormatting.GRAY);
			if(warp.description() != null)
				text.append(Component.literal("  " + warp.description()).withStyle(ChatFormatting.AQUA));
			builder.suggest("'" + warp.name() + "'", text);
		}
		return builder.buildFuture();
	}
}
