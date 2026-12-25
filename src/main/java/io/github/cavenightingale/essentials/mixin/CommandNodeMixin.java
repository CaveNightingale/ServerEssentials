package io.github.cavenightingale.essentials.mixin;

import java.util.function.Predicate;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.mojang.brigadier.tree.CommandNode;

import io.github.cavenightingale.essentials.misc.CommandSourceWithOutput;
import io.github.cavenightingale.essentials.utils.CommandNodeWithPermission;
import io.github.cavenightingale.essentials.utils.PermissionNodes;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionContextOwner;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.LevelBasedPermissionSet;

@Mixin(value = CommandNode.class, remap = false)
public class CommandNodeMixin implements CommandNodeWithPermission {
	@Shadow @Final private Predicate<Object> requirement;
	private Identifier permissionNode = null;
	private CommandNodeWithPermission permissionSource = null;

	@Override
	public void serveressential_setPermission(Identifier node) {
		permissionNode = node;
	}

	@Override
	public Identifier serveressential_getPermission() {
		if (permissionNode != null) {
			return permissionNode;
		}
		return permissionSource == null ? null : permissionSource.serveressential_getPermission();
	}

	@Override
	public void serveressential_setPermissionSource(CommandNodeWithPermission source) {
		permissionSource = source;
	}

	@Inject(method = "canUse", at = @At("HEAD"), cancellable = true)
	public void canUse(Object source, CallbackInfoReturnable<Boolean> cir) {
		Identifier permission = serveressential_getPermission();
		if (permission == null || !(source instanceof PermissionContextOwner owner)) {
			return;
		}
		PermissionContext context = owner.getPermissionContext();
		if (context == null) {
			return;
		}
		CommandSourceStack stack = context.get(PermissionContext.COMMAND_SOURCE_STACK);
		if (stack == null || !((CommandSourceWithOutput) stack).serveressentials_isPlayerOutput()) {
			return;
		}
		if (!context.checkPermission(PermissionNodes.of(permission), false)) {
			cir.setReturnValue(false);
			return;
		}
		cir.setReturnValue(requirement.test(stack.withPermission(LevelBasedPermissionSet.OWNER)));
	}
}
