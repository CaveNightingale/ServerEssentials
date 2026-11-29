package io.github.cavenightingale.essentials.mixin;

import io.github.cavenightingale.essentials.gui.PlayerMenu;
import io.github.cavenightingale.essentials.misc.SeatEntity;
import io.github.cavenightingale.essentials.utils.PlayerData;
import io.github.cavenightingale.essentials.utils.SavablePlayerData;
import io.netty.channel.ChannelFutureListener;
import net.minecraft.ChatFormatting;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundClearDialogPacket;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.game.ClientboundOpenBookPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

// we mixin here because ServerPlayNetworkHandler does not expire when player respawn
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerPlayerNetworkHandlerMixin extends ServerCommonPacketListenerImpl implements PlayerData, PlayerMenu.Connection {
	@Shadow public ServerPlayer player;
	boolean serverEssentials_afk = false;
	private SavablePlayerData serverEssentials_savablePlayerData = null;
	@Unique private PlayerMenu serveressentials_menu;

	public ServerPlayerNetworkHandlerMixin(MinecraftServer server, Connection connection, CommonListenerCookie cookie) {
		super(server, connection, cookie);
	}

	@Override
	public PlayerMenu serveressentials_getMenu() {
		return serveressentials_menu;
	}

	@Override
	public void serveressentials_setMenu(PlayerMenu menu) {
		serveressentials_menu = menu;
	}

	@Override
	public void send(Packet<?> packet, @Nullable ChannelFutureListener listener) {
		PlayerMenu menu = serveressentials_menu;
		if (menu != null && (packet instanceof ClientboundShowDialogPacket show && !menu.owns(show.dialog().value())
				|| packet instanceof ClientboundClearDialogPacket || packet instanceof ClientboundOpenScreenPacket
				|| packet instanceof ClientboundOpenBookPacket || packet instanceof ClientboundRespawnPacket
				|| packet instanceof ClientboundStartConfigurationPacket)) {
			serveressentials_menu = null;
		}
		super.send(packet, listener);
	}

	@Override
	public boolean isServerEssentials_afk() {
		return serverEssentials_afk;
	}

	@Override
	public void setServerEssentials_afk(boolean serverEssentials_afk) {
		if(this.serverEssentials_afk == serverEssentials_afk)
			return;
		this.serverEssentials_afk = serverEssentials_afk;
		if(serverEssentials_afk) {
			player.level().getServer().getPlayerList().broadcastSystemMessage(
					formats.miscAfkLeave.format(player.getGameProfile().name()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), false);
		} else {
			player.level().getServer().getPlayerList().broadcastSystemMessage(
					formats.miscAfkBack.format(player.getGameProfile().name()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC), false);
		}
	}

	@Override
	public SavablePlayerData getSavable() {
		return serverEssentials_savablePlayerData != null ? serverEssentials_savablePlayerData : (serverEssentials_savablePlayerData = SavablePlayerData.load(player.getUUID()));
	}

	@Inject(method = "onDisconnect", at = @At("HEAD"))
	public void onDisconnected(DisconnectionDetails details, CallbackInfo ci) {
		serveressentials_menu = null;
		if (player.getVehicle() instanceof SeatEntity seat) {
			player.stopRiding();
			seat.discardSeat();
		}
		if(serverEssentials_savablePlayerData != null)
			serverEssentials_savablePlayerData.save(player.getUUID());
	}
}
