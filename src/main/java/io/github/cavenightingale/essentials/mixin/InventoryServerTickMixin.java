package io.github.cavenightingale.essentials.mixin;

import java.util.function.BooleanSupplier;

import io.github.cavenightingale.essentials.inventory.ServerInventories;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public abstract class InventoryServerTickMixin {
	@Inject(method = "tickServer", at = @At("RETURN"))
	private void serveressentials$inventoryTick(BooleanSupplier haveTime, CallbackInfo ci) {
		// A target world may be paused because all players are offline.
		ServerInventories.tick((MinecraftServer) (Object) this);
	}
}
