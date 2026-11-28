package io.github.cavenightingale.essentials.mixin;

import java.util.function.Consumer;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.authlib.GameProfile;
import io.github.cavenightingale.essentials.misc.PlayerLoginReservations;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.server.network.config.PrepareSpawnTask;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerConfigurationPacketListenerImpl.class)
public abstract class ServerConfigurationPacketListenerMixin extends ServerCommonPacketListenerImpl {
	@Shadow @Final private GameProfile gameProfile;
	@Unique private boolean serveressentials$reserved;

	private ServerConfigurationPacketListenerMixin(MinecraftServer server, Connection connection, CommonListenerCookie cookie) {
		super(server, connection, cookie);
	}

	@WrapOperation(method = "startNextTask", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/network/ConfigurationTask;start(Ljava/util/function/Consumer;)V"))
	private synchronized void serveressentials$startTask(ConfigurationTask task, Consumer<Packet<?>> packets, Operation<Void> original) {
		if (task instanceof PrepareSpawnTask && !this.serveressentials$reserved) {
			if (!PlayerLoginReservations.forServer(this.server).tryJoin(this.gameProfile.id())) {
				this.disconnect(PlayerLoginReservations.INVENTORY_IN_USE);
				return;
			}
			this.serveressentials$reserved = true;
		}
		try {
			original.call(task, packets);
		} catch (RuntimeException | Error e) {
			this.serveressentials$release();
			throw e;
		}
	}

	@WrapOperation(method = "handleConfigurationFinished", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/network/config/PrepareSpawnTask;spawnPlayer(Lnet/minecraft/network/Connection;Lnet/minecraft/server/network/CommonListenerCookie;)Lnet/minecraft/server/level/ServerPlayer;"))
	private synchronized ServerPlayer serveressentials$spawn(PrepareSpawnTask task, Connection connection,
			CommonListenerCookie cookie, Operation<ServerPlayer> original) {
		try {
			return original.call(task, connection, cookie);
		} finally {
			this.serveressentials$release();
		}
	}

	@Inject(method = "onDisconnect", at = @At("TAIL"))
	private void serveressentials$onDisconnect(DisconnectionDetails details, CallbackInfo ci) {
		this.serveressentials$release();
	}

	@Unique
	private synchronized void serveressentials$release() {
		if (this.serveressentials$reserved) {
			PlayerLoginReservations.forServer(this.server).endJoin(this.gameProfile.id());
			this.serveressentials$reserved = false;
		}
	}
}
