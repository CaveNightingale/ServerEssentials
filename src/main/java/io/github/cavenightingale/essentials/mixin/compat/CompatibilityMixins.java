package io.github.cavenightingale.essentials.mixin.compat;

import io.github.cavenightingale.essentials.compat.FloodgateSupport;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

public final class CompatibilityMixins implements IMixinConfigPlugin {
	public CompatibilityMixins() {
	}

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		return FloodgateSupport.isInstalled() && (mixinClassName.endsWith("FloodgateWhitelistMixin")
				|| FabricLoader.getInstance().isModLoaded("fabricproxy-lite"));
	}

	@Override
	public void onLoad(String mixinPackage) {}

	@Override
	public String getRefMapperConfig() { return null; }

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

	@Override
	public List<String> getMixins() { return null; }

	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
