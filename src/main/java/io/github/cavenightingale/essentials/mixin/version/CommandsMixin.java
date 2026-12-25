package io.github.cavenightingale.essentials.mixin.version;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import com.mojang.brigadier.CommandDispatcher;

import io.github.cavenightingale.essentials.utils.CommandsWithDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

@Mixin(Commands.class)
public class CommandsMixin implements CommandsWithDispatcher {
	@Unique
	private CommandDispatcher<CommandSourceStack> serveressentials_dispatcher;

	@ModifyArg(
			method = "<init>",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/commands/SuggestionBox;fromFullTree(Lcom/mojang/brigadier/CommandDispatcher;)Lnet/minecraft/commands/SuggestionBox;"),
			index = 0
	)
	private CommandDispatcher<CommandSourceStack> serveressentials_captureDispatcher(CommandDispatcher<CommandSourceStack> dispatcher) {
		this.serveressentials_dispatcher = dispatcher;
		return dispatcher;
	}

	@Override
	public CommandDispatcher<CommandSourceStack> serveressentials_getDispatcher() {
		return this.serveressentials_dispatcher;
	}
}
