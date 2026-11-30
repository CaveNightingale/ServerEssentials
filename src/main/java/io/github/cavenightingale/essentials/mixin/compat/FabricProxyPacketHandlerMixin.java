package io.github.cavenightingale.essentials.mixin.compat;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import io.github.cavenightingale.essentials.compat.FloodgateLogin;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "one.oktw.PacketHandler", remap = false)
public abstract class FabricProxyPacketHandlerMixin {
	@WrapWithCondition(method = "lambda$handleVelocityPacket$0", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/network/ServerLoginPacketListenerImpl;handleHello(Lnet/minecraft/network/protocol/login/ServerboundHelloPacket;)V"))
	private boolean serveressentials_replayHello(ServerLoginPacketListenerImpl handler, ServerboundHelloPacket packet) {
		// FabricProxy-Lite still verifies the signed response and installs the forwarded profile.
		return !((FloodgateLogin) handler).serveressentials_sentFloodgateQuery();
	}
}
