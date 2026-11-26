package io.github.cavenightingale.essentials.commands;

import java.util.List;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.ContextChain;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;
import io.github.cavenightingale.essentials.EssentialsCommands;
import io.github.cavenightingale.essentials.misc.CommandSourceWithOutput;
import io.github.cavenightingale.essentials.misc.Skull;
import io.github.cavenightingale.essentials.rcon.BetterRconCommandSource;
import io.github.cavenightingale.essentials.utils.CommandNodeWithPermission;
import io.github.cavenightingale.essentials.utils.Config;
import io.github.cavenightingale.essentials.utils.ServerTranslation;
import io.github.cavenightingale.essentials.utils.Updater;
import io.github.cavenightingale.essentials.utils.Warps;
import me.lucko.fabric.api.permissions.v0.Permissions;
import net.minecraft.commands.CommandResultCallback;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.commands.execution.ChainModifiers;
import net.minecraft.commands.execution.CommandQueueEntry;
import net.minecraft.commands.execution.CustomCommandExecutor;
import net.minecraft.commands.execution.ExecutionControl;
import net.minecraft.commands.execution.Frame;
import net.minecraft.commands.execution.tasks.BuildContexts;

import static io.github.cavenightingale.essentials.utils.CommandPredicates.opLevel;
import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

public class ServerEssentialsCommand {
	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("serveressentials")
				.then(betterRcon("better-rcon-with-return", false))
				.then(betterRcon("better-rcon-with-return-and-json", true))
				.then(RunOnCommand.build())
				.then(Commands.literal("update").requires(ServerEssentialsCommand::canUseAdminCommand).executes(ctx -> {
					Updater.tryUpdateHome(ctx.getSource().getServer());
					Updater.tryUpdateTranslation();
					Updater.tryUpdateWarp();
					Updater.tryUpdateConfig();
					EssentialsCommands.resendCommandTree(ctx.getSource().getServer());
					ctx.getSource().sendSuccess(() -> formats.sessUpdated.format(), true);
					return 1;
				}))
				.then(Commands.literal("reload").requires(ServerEssentialsCommand::canUseAdminCommand).executes(ctx -> {
					formats = Config.load(ServerTranslation.class, "translation");
					Config.config = Config.load(Config.class, "config");
					Warps.warps = Config.load(Warps.class, "warps");
					EssentialsCommands.resendCommandTree(ctx.getSource().getServer());
					ctx.getSource().sendSuccess(() -> formats.sessReloaded.format(), true);
					return 1;
				}))
				.then(Commands.literal("view-distance").requires(ServerEssentialsCommand::canUseAdminCommand).executes(ctx -> {
					int distance = ctx.getSource().getServer().getPlayerList().getViewDistance();
					ctx.getSource().sendSuccess(() -> formats.sessViewDistance.format(distance), false);
					return distance;
				}).then(Commands.argument("distance", IntegerArgumentType.integer(4, 32)).requires(opLevel(3)).executes(ctx -> {
					int distance = IntegerArgumentType.getInteger(ctx, "distance");
					ctx.getSource().getServer().getPlayerList().setViewDistance(distance);
					ctx.getSource().sendSuccess(() -> formats.sessViewDistanceUpdated.format(distance), true);
					return 1;
				})))
				.then(Commands.literal("skull").requires(ServerEssentialsCommand::canUseAdminCommand).then(Commands.argument("profile", GameProfileArgument.gameProfile()).executes(ctx -> {
					Skull.give(GameProfileArgument.getGameProfiles(ctx, "profile").stream()
							.map(id -> new com.mojang.authlib.GameProfile(id.id(), id.name()))
							.toList(), ctx.getSource().getPlayerOrException(), ctx.getSource());
					return 1;
				}))));
	}

	private static boolean canUseAdminCommand(CommandSourceStack source) {
		if (opLevel(4).test(source)) {
			return true;
		}
		if (!((CommandSourceWithOutput) source).serveressentials_isPlayerOutput()) {
			return false;
		}
		// Existing permission assignments on the namespace can also grant access to these commands.
		CommandNode<CommandSourceStack> parent = source.getServer().getCommands().getDispatcher().getRoot().getChild("serveressentials");
		if (parent instanceof CommandNodeWithPermission permissions) {
			String permission = permissions.serveressential_getPermission();
			return permission != null && Permissions.check(source, permission);
		}
		return false;
	}

	private static LiteralArgumentBuilder<CommandSourceStack> betterRcon(String name, boolean json) {
		CustomCommandExecutor.CommandAdapter<CommandSourceStack> executor =
				(source, step, modifiers, output) -> runBetterRconCommand(source, step, modifiers, output, json);
		return Commands.literal(name)
				.requires(source -> opLevel(4).test(source)
						&& ((CommandSourceWithOutput) source).serveressentials_getOutput() instanceof BetterRconCommandSource)
				.then(Commands.argument("command", StringArgumentType.string()).executes(executor));
	}

	private static void runBetterRconCommand(CommandSourceStack source, ContextChain<CommandSourceStack> step,
			ChainModifiers modifiers, ExecutionControl<CommandSourceStack> output, boolean json) {
		CommandSource commandSource = ((CommandSourceWithOutput) source).serveressentials_getOutput();
		if (!(commandSource instanceof BetterRconCommandSource rcon)) {
			return;
		}

		CommandResultCallback sendResult = rcon.startReturnResponse(json) ? rcon::sendReturnValue : CommandResultCallback.EMPTY;
		String command = Commands.trimOptionalPrefix(StringArgumentType.getString(step.getTopContext(), "command"));
		CommandSourceStack innerSource = source.clearCallbacks();
		ParseResults<CommandSourceStack> parse = innerSource.dispatcher().parse(command, innerSource);
		ContextChain<CommandSourceStack> chain;
		try {
			Commands.validateParseResults(parse);
			chain = ContextChain.tryFlatten(parse.getContext().build(command))
					.orElseThrow(() -> CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownCommand().createWithContext(parse.getReader()));
		} catch (CommandSyntaxException e) {
			source.handleError(e, modifiers.isForked(), output.tracer());
			sendResult.onFailure();
			return;
		}

		output.queueNext((context, parentFrame) -> {
			// A child frame keeps the inner command's return from discarding its caller's work.
			int depth = parentFrame.depth() + 1;
			Frame.FrameControl frameControl = context.frameControlForDepth(depth);
			Frame frame = new Frame(depth, sendResult, frameControl);
			BuildContexts.Continuation<CommandSourceStack> commandAction =
					new BuildContexts.Continuation<>(command, chain, ChainModifiers.DEFAULT.setReturn(), innerSource, List.of(innerSource));
			context.queueNext(new CommandQueueEntry<>(frame, commandAction));
			// This fallback must survive a nested return that discards the child frame.
			context.queueNext(new CommandQueueEntry<>(parentFrame, (ignoredContext, ignoredFrame) -> sendResult.onFailure()));
		});
	}
}
