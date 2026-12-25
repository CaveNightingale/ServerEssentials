package io.github.cavenightingale.essentials.utils;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;

public interface CommandsWithDispatcher {
	CommandDispatcher<CommandSourceStack> serveressentials_getDispatcher();
}
