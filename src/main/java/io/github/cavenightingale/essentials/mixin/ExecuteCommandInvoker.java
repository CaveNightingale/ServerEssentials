package io.github.cavenightingale.essentials.mixin;

import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.commands.ExecuteCommand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ExecuteCommand.class)
public interface ExecuteCommandInvoker {
	@Invoker("wrapStores")
	static ArgumentBuilder<CommandSourceStack, ?> serveressentials_wrapStores(LiteralCommandNode<CommandSourceStack> redirect,
			LiteralArgumentBuilder<CommandSourceStack> literal, boolean storeResult) {
		throw new AssertionError();
	}
}
