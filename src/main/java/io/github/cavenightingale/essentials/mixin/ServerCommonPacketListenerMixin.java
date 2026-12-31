package io.github.cavenightingale.essentials.mixin;

import io.github.cavenightingale.essentials.gui.PlayerMenu;
import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundClearDialogPacket;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.game.ClientboundOpenBookPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class ServerCommonPacketListenerMixin {
	@Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;)V", at = @At("HEAD"))
	private void serveressentials_clearMenuForOutgoingPacket(Packet<?> packet,
			@Nullable ChannelFutureListener listener, CallbackInfo ci) {
		if (!(this instanceof PlayerMenu.Connection connection)) {
			return;
		}
		PlayerMenu menu = connection.serveressentials_getMenu();
		if (menu != null && (packet instanceof ClientboundShowDialogPacket show && !menu.owns(show.dialog().value())
				|| packet instanceof ClientboundClearDialogPacket || packet instanceof ClientboundOpenScreenPacket
				|| packet instanceof ClientboundOpenBookPacket || packet instanceof ClientboundRespawnPacket
				|| packet instanceof ClientboundStartConfigurationPacket)) {
			connection.serveressentials_setMenu(null);
		}
	}
}
