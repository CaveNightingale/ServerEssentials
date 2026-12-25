package io.github.cavenightingale.essentials.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import io.github.cavenightingale.essentials.Essentials;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRules;

@Mixin(LargeFireball.class)
public class FireballMixin {
	@Redirect(method = "explode", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/gamerules/GameRules;get(Lnet/minecraft/world/level/gamerules/GameRule;)Ljava/lang/Object;"))
	private Object serveressentials$ghastGriefing(GameRules instance, GameRule<?> rule) {
		if (rule == GameRules.MOB_GRIEFING) {
			return instance.get(Essentials.gameruleGhastGriefing);
		}
		return instance.get(rule);
	}

	@Redirect(method = "explode", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/Level$ExplosionInteraction;MOB:Lnet/minecraft/world/level/Level$ExplosionInteraction;"))
	private Level.ExplosionInteraction serveressentials$ghastExplosionInteraction() {
		LargeFireball fireball = (LargeFireball) (Object) this;
		if (fireball.level() instanceof ServerLevel serverLevel && !serverLevel.getGameRules().get(Essentials.gameruleGhastGriefing)) {
			return Level.ExplosionInteraction.NONE;
		}
		return Level.ExplosionInteraction.TNT;
	}
}
