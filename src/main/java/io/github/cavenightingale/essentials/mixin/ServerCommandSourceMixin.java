package io.github.cavenightingale.essentials.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import io.github.cavenightingale.essentials.misc.CommandSourceWithOutput;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;

@Mixin(CommandSourceStack.class)
public abstract class ServerCommandSourceMixin implements CommandSourceWithOutput {
    @Shadow @Final private CommandSource source;

    @Override
    public CommandSource serveressentials_getOutput() {
        return source;
    }
}
