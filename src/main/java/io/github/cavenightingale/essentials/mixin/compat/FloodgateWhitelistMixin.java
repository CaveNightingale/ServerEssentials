package io.github.cavenightingale.essentials.mixin.compat;

import io.github.cavenightingale.essentials.utils.Config;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "org.geysermc.floodgate.core.command.WhitelistCommand", remap = false)
public abstract class FloodgateWhitelistMixin {
	@Inject(method = "shouldRegister", at = @At("HEAD"), cancellable = true)
	private void serveressentials_replaceWhitelist(CallbackInfoReturnable<Boolean> callback) {
		if (Config.config.fwhitelistEnabled) {
			callback.setReturnValue(false);
		}
	}
}
