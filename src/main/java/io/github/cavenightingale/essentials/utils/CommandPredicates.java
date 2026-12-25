package io.github.cavenightingale.essentials.utils;

import java.util.function.Predicate;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.PermissionLevel;

public class CommandPredicates {
	public static Predicate<CommandSourceStack> opLevel(int permissionLevel) {
		PermissionCheck check = switch (permissionLevel) {
			case 0 -> CommandPermissionLevels.LEVEL_ALL;
			case 1 -> CommandPermissionLevels.LEVEL_MODERATORS;
			case 2 -> CommandPermissionLevels.LEVEL_GAMEMASTERS;
			case 3 -> CommandPermissionLevels.LEVEL_ADMINS;
			default -> CommandPermissionLevels.LEVEL_OWNERS;
		};
		return Commands.hasPermission(check);
	}

	public static boolean hasOpLevel(PermissionContext context, int permissionLevel) {
		if (permissionLevel < 0 || permissionLevel > PermissionLevel.OWNERS.id()) {
			return false;
		}
		CommandSourceStack source = context.get(PermissionContext.COMMAND_SOURCE_STACK);
		return source != null ? opLevel(permissionLevel).test(source)
				: context.permissionLevel().isEqualOrHigherThan(PermissionLevel.byId(permissionLevel));
	}
}
