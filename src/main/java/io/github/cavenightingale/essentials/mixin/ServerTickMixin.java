package io.github.cavenightingale.essentials.mixin;

import java.util.function.BooleanSupplier;

import io.github.cavenightingale.essentials.inventory.ServerInventories;
import io.github.cavenightingale.essentials.rcon.BetterRcon;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public abstract class ServerTickMixin {
	@Inject(method = "tickServer", at = @At("RETURN"))
	private void serveressentials$finishTick(BooleanSupplier haveTime, CallbackInfo ci) {
		// The early return for an empty server skips Fabric's tick events.
		ServerInventories.tick((MinecraftServer) (Object) this);
		var peers = BetterRcon.peers();
		if (peers != null) {
			peers.throwPendingChatCrash();
		}
	}
}
