package io.github.cavenightingale.essentials.misc;

import net.minecraft.commands.CommandSource;
import net.minecraft.server.level.ServerPlayer;

public interface CommandSourceWithOutput {
    CommandSource serveressentials_getOutput();

    default boolean serveressentials_isPlayerOutput() {
        return serveressentials_getOutput().getClass().getEnclosingClass() == ServerPlayer.class;
    }
}
