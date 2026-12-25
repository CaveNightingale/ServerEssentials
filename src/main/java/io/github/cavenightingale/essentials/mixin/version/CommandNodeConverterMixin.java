package io.github.cavenightingale.essentials.mixin.version;

import java.util.Map;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.brigadier.tree.CommandNode;

import io.github.cavenightingale.essentials.utils.CommandNodeWithPermission;

@Mixin(targets = "net.minecraft.commands.CommandBox$NodeConverter")
public class CommandNodeConverterMixin {
	@Shadow @Final private Map<CommandNode<?>, CommandNode<?>> clonedNodes;

	@Inject(method = "cloneNode", at = @At("TAIL"))
	private void serveressentials_copyPermission(CommandNode<?> source, CommandNode<?> target, CallbackInfo ci) {
		CommandNode<?> clone = clonedNodes.get(source);
		if (source instanceof CommandNodeWithPermission sourcePermission
				&& clone instanceof CommandNodeWithPermission targetPermission) {
			targetPermission.serveressential_setPermissionSource(sourcePermission);
		}
	}
}
