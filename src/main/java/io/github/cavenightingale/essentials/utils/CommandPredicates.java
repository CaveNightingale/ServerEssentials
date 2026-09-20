package io.github.cavenightingale.essentials.utils;

import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.permissions.PermissionCheck;

public class CommandPredicates {
	public static Predicate<CommandSourceStack> opLevel(int permissionLevel) {
		PermissionCheck check = switch (permissionLevel) {
			case 0 -> Commands.LEVEL_ALL;
			case 1 -> Commands.LEVEL_MODERATORS;
			case 2 -> Commands.LEVEL_GAMEMASTERS;
			case 3 -> Commands.LEVEL_ADMINS;
			default -> Commands.LEVEL_OWNERS;
		};
		return Commands.hasPermission(check);
	}
}
