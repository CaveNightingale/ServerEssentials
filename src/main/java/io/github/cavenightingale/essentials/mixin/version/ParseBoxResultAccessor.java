package io.github.cavenightingale.essentials.mixin.version;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import com.mojang.brigadier.ParseResults;

import net.minecraft.commands.ParseContext;

@Mixin(targets = "net.minecraft.commands.ParseBox$Result")
public interface ParseBoxResultAccessor {
	@Accessor("parseResults")
	ParseResults<ParseContext> serveressentials_getParseResults();
}
