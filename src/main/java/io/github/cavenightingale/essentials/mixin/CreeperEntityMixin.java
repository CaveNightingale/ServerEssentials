package io.github.cavenightingale.essentials.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import io.github.cavenightingale.essentials.Essentials;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.Level;

@Mixin(Creeper.class)
public class CreeperEntityMixin {
	@Redirect(method = "explodeCreeper", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/Level$ExplosionInteraction;MOB:Lnet/minecraft/world/level/Level$ExplosionInteraction;"))
	private Level.ExplosionInteraction serveressentials$creeperGriefing() {
		Creeper creeper = (Creeper) (Object) this;
		if (creeper.level() instanceof ServerLevel serverLevel && !serverLevel.getGameRules().get(Essentials.gameruleCreeperGriefing)) {
			return Level.ExplosionInteraction.NONE;
		}
		return Level.ExplosionInteraction.TNT;
	}
}
