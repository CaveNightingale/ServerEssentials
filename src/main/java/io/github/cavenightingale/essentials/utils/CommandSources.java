package io.github.cavenightingale.essentials.utils;

import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionContextOwner;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class CommandSources {
	private CommandSources() {}

	public static CommandSourceStack of(Object source) {
		if (source instanceof CommandSourceStack stack) {
			return stack;
		}
		if (source instanceof PermissionContextOwner owner) {
			PermissionContext context = owner.getPermissionContext();
			if (context != null) {
				CommandSourceStack stack = context.get(PermissionContext.COMMAND_SOURCE_STACK);
				if (stack != null) {
					return stack;
				}
				if (context.get(PermissionContext.ENTITY) instanceof ServerPlayer player) {
					return player.createCommandSourceStack();
				}
				MinecraftServer server = context.get(PermissionContext.SERVER);
				if (server != null) {
					return server.createCommandSourceStack();
				}
			}
		}
		if (source instanceof SuggestionContext suggestion) {
			if (suggestion.entity() instanceof ServerPlayer player) {
				return player.createCommandSourceStack();
			}
			if (suggestion.server() != null) {
				return suggestion.server().createCommandSourceStack();
			}
		}
		return null;
	}
}
