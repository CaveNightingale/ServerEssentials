package io.github.cavenightingale.essentials.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import io.github.cavenightingale.essentials.misc.SeatEntity;
import io.github.cavenightingale.essentials.utils.Config;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

@Mixin(ServerPlayerGameMode.class)
public class ServerPlayerInteractionManagerMixin {
	@Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
	private void onOnUse(ServerPlayer player, Level world, ItemStack stack, InteractionHand hand, BlockHitResult hitResult, CallbackInfoReturnable<InteractionResult> cir) {
		if(!Config.config.sitEnabled || player.isShiftKeyDown() || !stack.isEmpty())
			return;
		BlockPos pos = hitResult.getBlockPos();
		if(SeatEntity.isSeat(world.getBlockState(pos)) && SeatEntity.sit(player, pos, -0.5)) {
			cir.setReturnValue(InteractionResult.SUCCESS_SERVER);
		}
	}
}
