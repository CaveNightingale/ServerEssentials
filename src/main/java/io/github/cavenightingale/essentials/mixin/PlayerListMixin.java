package io.github.cavenightingale.essentials.mixin;

import java.net.SocketAddress;

import io.github.cavenightingale.essentials.inventory.ServerInventories;
import io.github.cavenightingale.essentials.misc.PlayerLoginReservations;
import io.github.cavenightingale.essentials.utils.BedrockProfileCache;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerList.class)
public class PlayerListMixin {
	@Inject(method = "remove", at = @At("HEAD"))
	private void serveressentials$closeInventoryBeforeLogout(ServerPlayer player, CallbackInfo ci) {
		ServerInventories inventories = ServerInventories.get(player.level().getServer());
		if (inventories != null) {
			inventories.closeBeforePlayerSave(player);
		}
	}

	@Inject(method = "canPlayerLogin", at = @At("HEAD"), cancellable = true)
	public void cacheBedrockProfile(SocketAddress address, NameAndId profile, CallbackInfoReturnable<Component> cir) {
		// Record the resolved login identity before whitelist or ban checks can reject it.
		if (profile.id().getMostSignificantBits() == 0) {
			BedrockProfileCache.cache.remember(profile.id(), profile.name());
		}
		if (PlayerLoginReservations.forServer(((PlayerList) (Object) this).getServer()).isInventoryOpen(profile.id())) {
			cir.setReturnValue(PlayerLoginReservations.INVENTORY_IN_USE);
		}
	}
}
