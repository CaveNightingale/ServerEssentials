package io.github.cavenightingale.essentials.rcon;

import java.util.List;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.context.ContextChain;
import com.mojang.brigadier.context.ParsedCommandNode;
import io.github.cavenightingale.essentials.misc.CommandSourceWithOutput;
import net.minecraft.commands.CommandResultCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.execution.ChainModifiers;
import net.minecraft.commands.execution.CommandQueueEntry;
import net.minecraft.commands.execution.CustomModifierExecutor;
import net.minecraft.commands.execution.ExecutionControl;
import net.minecraft.commands.execution.Frame;
import net.minecraft.commands.execution.tasks.BuildContexts;

public record BetterRconReturnModifier(boolean json) implements CustomModifierExecutor.ModifierAdapter<CommandSourceStack> {
	public static final String WITH_RETURN = "better-rcon-with-return";
	public static final String WITH_RETURN_AND_JSON = "better-rcon-with-return-and-json";

	@Override
	public void apply(CommandSourceStack originalSource, List<CommandSourceStack> currentSources,
			ContextChain<CommandSourceStack> currentStep, ChainModifiers modifiers, ExecutionControl<CommandSourceStack> output) {
		ContextChain<CommandSourceStack> next = currentStep.nextStage();
		String command = next.getTopContext().getInput();
		for (CommandSourceStack source : currentSources) {
			if (((CommandSourceWithOutput) source).serveressentials_getOutput() instanceof BetterRconCommandSource rcon) {
				CommandResultCallback result = rcon.startReturnResponse(this.json) ? rcon::sendReturnValue : CommandResultCallback.EMPTY;
				CommandSourceStack innerSource = source.clearCallbacks();
				output.queueNext((context, parentFrame) -> {
					CommandResultCallback caller = source.callback();
					if (modifiers.isReturn()) {
						caller = CommandResultCallback.chain(caller, parentFrame.returnValueConsumer());
					}
					CommandResultCallback callbacks = CommandResultCallback.chain(result, caller);
					CommandResultCallback report = new CommandResultCallback() {
						private boolean reported;

						@Override
						public void onResult(boolean success, int value) {
							if (!this.reported) {
								this.reported = true;
								callbacks.onResult(success, value);
							}
						}
					};
					int depth = parentFrame.depth() + 1;
					Frame child = new Frame(depth, report, context.frameControlForDepth(depth));
					context.queueNext(new CommandQueueEntry<>(child,
							new BuildContexts.Continuation<>(command, next, modifiers.setReturn(), innerSource, List.of(innerSource))));
					// A nested return can discard the child frame before the command reports a result.
					context.queueNext(new CommandQueueEntry<>(parentFrame, (ignoredContext, ignoredFrame) -> report.onFailure()));
				});
			}
		}
	}

	public static void prepareParseFailure(ParseResults<CommandSourceStack> parse, BetterRconCommandSource source) {
		if (!parse.getReader().canRead() && parse.getContext().getLastChild().getCommand() != null) {
			return;
		}
		// Vanilla reports syntax errors before invoking the redirect modifier.
		for (CommandContextBuilder<CommandSourceStack> context = parse.getContext(); context != null; context = context.getChild()) {
			for (ParsedCommandNode<CommandSourceStack> node : context.getNodes()) {
				if (node.getNode().getRedirectModifier() instanceof BetterRconReturnModifier modifier) {
					source.startReturnResponse(modifier.json());
					return;
				}
			}
		}
	}
}
