package io.github.cavenightingale.essentials.mixin;

import java.util.Collections;
import java.util.Set;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.authlib.GameProfile;

import io.github.cavenightingale.essentials.commands.HomeCommand;
import io.github.cavenightingale.essentials.inventory.ServerInventories;
import io.github.cavenightingale.essentials.misc.SeatEntity;
import io.github.cavenightingale.essentials.misc.Skull;
import io.github.cavenightingale.essentials.utils.Config;
import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerEntityMixin extends Player {
	public ServerPlayerEntityMixin(Level world, GameProfile profile) {
		super(world, profile);
	}

	@Redirect(method = "startRiding", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;teleport(Lnet/minecraft/world/entity/PositionMoveRotation;Ljava/util/Set;)V"))
	private void serveressentials$skipSeatTeleport(ServerGamePacketListenerImpl connection, PositionMoveRotation pos, Set<Relative> relatives) {
		if (getVehicle() instanceof SeatEntity) {
			return;
		}
		connection.teleport(pos, relatives);
	}

	@Inject(method = "setRespawnPosition", at = @At("HEAD"))
	private void onSetSpawnPoint(CallbackInfo ci) {
		HomeCommand.setHome((ServerPlayer) (Object) this, "spawn", null, formats.homeSpawn.formatAsString());
	}

	@Inject(method = "die", at = @At("HEAD"))
	private void onOnDeath(DamageSource src, CallbackInfo ci) {
		ServerPlayer dying = (ServerPlayer) (Object) this;
		ServerInventories inventories = ServerInventories.get(dying.level().getServer());
		if (inventories != null) {
			inventories.playerDying(dying);
		}
		HomeCommand.setHome((ServerPlayer) (Object) this, "back", null, formats.homeDeath.formatAsString());
		if(Config.config.dropSkullOnDeath && getLastHurtByMob() instanceof ServerPlayer player && player.gameMode.isSurvival()) {
			Skull.give(Collections.singleton(getGameProfile()), (ServerPlayer) (Object) this, null);
		}
	}
}
