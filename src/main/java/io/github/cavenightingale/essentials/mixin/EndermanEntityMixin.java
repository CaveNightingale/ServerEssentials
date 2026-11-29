package io.github.cavenightingale.essentials.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import io.github.cavenightingale.essentials.Essentials;
import io.github.cavenightingale.essentials.compat.MinecraftCompat;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRules;

@Mixin(targets = {
		MinecraftCompat.ENDERMAN_CLASS + "$EndermanTakeBlockGoal",
		MinecraftCompat.ENDERMAN_CLASS + "$EndermanLeaveBlockGoal"
})
public class EndermanEntityMixin {
	@Redirect(method = "canUse", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/gamerules/GameRules;get(Lnet/minecraft/world/level/gamerules/GameRule;)Ljava/lang/Object;"))
	private Object serveressentials$endermanGriefing(GameRules instance, GameRule<?> rule) {
		if (rule == GameRules.MOB_GRIEFING) {
			return instance.get(Essentials.gameruleEndermanGriefing);
		}
		return instance.get(rule);
	}
}
