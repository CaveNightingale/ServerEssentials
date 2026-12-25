package io.github.cavenightingale.essentials.commands;

import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;

import java.util.Map;

import com.mojang.brigadier.RedirectModifier;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.github.cavenightingale.essentials.Essentials;
import io.github.cavenightingale.essentials.misc.CommandSourceWithOutput;
import io.github.cavenightingale.essentials.mixin.ExecuteCommandInvoker;
import io.github.cavenightingale.essentials.rcon.BetterRcon;
import io.github.cavenightingale.essentials.rcon.BetterRconPear;
import io.github.cavenightingale.essentials.rcon.BetterRconPeers;
import io.github.cavenightingale.essentials.EssentialsCommands;
import io.github.cavenightingale.essentials.utils.Config;
import net.minecraft.commands.CommandResultCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import static io.github.cavenightingale.essentials.rcon.BetterRconReturnModifier.WITH_RETURN_AND_JSON;
import static io.github.cavenightingale.essentials.utils.CommandPredicates.hasOpLevel;

public final class RunOnCommand {
	public static LiteralArgumentBuilder<CommandSourceStack> build() {
		LiteralCommandNode<CommandSourceStack> storeRedirect = Commands.literal("run-on-store").build();
		return Commands.literal("run-on").requires(PermissionPredicates.custom(
				context -> hasOpLevel(context, Config.config.runOnPermissionLevel), false))
				.then(Commands.argument("server_name", StringArgument.string())
						.suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> SuggestionContext.suggest(peers().keySet(), builder)))
						.then(Commands.argument("command", StringArgument.string())
								.executes(ctx -> run(ctx, null, null))
								.then(then(null))
								.then(Commands.literal("store")
										.then(store(storeRedirect, true))
										.then(store(storeRedirect, false)))));
	}

	private static ArgumentBuilder<CommandSourceStack, ?> store(LiteralCommandNode<CommandSourceStack> redirect, boolean result) {
		LiteralArgumentBuilder<CommandSourceStack> literal = Commands.literal(result ? "result" : "success");
		CommandNode<CommandSourceStack> stores = ExecuteCommandInvoker.serveressentials_wrapStores(redirect, literal, result).build();
		return adaptStore(stores);
	}

	private static ArgumentBuilder<CommandSourceStack, ?> adaptStore(CommandNode<CommandSourceStack> node) {
		ArgumentBuilder<CommandSourceStack, ?> builder = node.createBuilder();
		RedirectModifier<CommandSourceStack> modifier = node.getRedirectModifier();
		if (modifier != null) {
			// The vanilla redirect installs the store callback. The local command invokes it when the peer replies.
			builder.forward(null, null, false)
					.executes(ctx -> run(ctx, modifier, null))
					.then(then(modifier));
		}
		for (CommandNode<CommandSourceStack> child : node.getChildren()) {
			builder.then(adaptStore(child));
		}
		return builder;
	}

	private static LiteralArgumentBuilder<CommandSourceStack> then(RedirectModifier<CommandSourceStack> store) {
		return Commands.literal("then").then(Commands.argument("then_command", StringArgument.greedyString())
				.executes(ctx -> run(ctx, store, StringArgumentType.getString(ctx, "then_command"))));
	}

	private static int run(CommandContext<CommandSourceStack> ctx, RedirectModifier<CommandSourceStack> store,
			String thenCommand) throws CommandSyntaxException {
		CommandSourceStack source = ctx.getSource().clearCallbacks();
		// Functions can retain a parsed command across changes to the configured permission level.
		CommandNode<CommandSourceStack> namespace = EssentialsCommands.commandRoot(source.getServer()).getChild("serveressentials");
		if (!namespace.canUse(source) || !namespace.getChild("run-on").canUse(source)) {
			source.sendFailure(Component.translatable("command.failed"));
			return 0;
		}

		String name = StringArgumentType.getString(ctx, "server_name");
		BetterRconPear peer = peers().get(name);
		if (peer == null) {
			source.sendFailure(Component.literal("Unknown adjacent server: " + name));
			return 0;
		}

		String command = StringArgumentType.getString(ctx, "command");
		if (!peer.allows(command)) {
			source.sendFailure(Component.literal("Command is not allowed on adjacent server: " + name));
			return 0;
		}

		CommandResultCallback storeResult = store == null ? CommandResultCallback.EMPTY
				: store.apply(ctx.copyFor(source)).iterator().next().callback();
		BetterRconPeers connections = BetterRcon.peers();
		if (connections == null) {
			Essentials.LOGGER.warn("[BetterRCON] Cannot run command on {} while the server is stopping", name);
			return 1;
		}
		String remoteCommand = "serveressentials " + WITH_RETURN_AND_JSON + " " + command;
		connections.execute(name, peer, remoteCommand, message -> {
			if (!source.isSilent()) {
				((CommandSourceWithOutput) source).serveressentials_getOutput().sendSystemMessage(message);
			}
		}, (success, value) -> {
			try {
				storeResult.onResult(success, value);
			} catch (RuntimeException e) {
				Essentials.LOGGER.warn("[BetterRCON] Cannot store command result from peer {}", name, e);
			}
			if (thenCommand != null) {
				source.getServer().getCommands().performPrefixedCommand(source, thenCommand);
			}
		});
		return 1;
	}

	private static Map<String, BetterRconPear> peers() {
		Map<String, BetterRconPear> peers = Config.config.adjacentServers;
		return peers == null ? Map.of() : peers;
	}
}
