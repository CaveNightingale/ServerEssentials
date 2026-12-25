package io.github.cavenightingale.essentials.utils;

import java.util.UUID;

import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.minecraft.server.permissions.PermissionLevel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public final class CommandPredicatesTest {
	@Test
	public void checksLevelsWithoutACommandSourceStack() {
		PermissionContext function = context(PermissionLevel.GAMEMASTERS);
		assertTrue(CommandPredicates.hasOpLevel(function, 2));
		assertFalse(CommandPredicates.hasOpLevel(function, 3));
	}

	@Test
	public void deniesDisabledLevelsEvenForOwners() {
		PermissionContext owner = context(PermissionLevel.OWNERS);
		assertTrue(CommandPredicates.hasOpLevel(owner, 4));
		assertFalse(CommandPredicates.hasOpLevel(owner, 5));
		assertFalse(CommandPredicates.hasOpLevel(owner, Integer.MAX_VALUE));
		assertFalse(CommandPredicates.hasOpLevel(owner, -1));
	}

	private static PermissionContext context(PermissionLevel level) {
		return PermissionContext.create(new UUID(0, 0), PermissionContext.Type.OTHER, level);
	}
}
