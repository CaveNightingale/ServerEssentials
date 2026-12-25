package io.github.cavenightingale.essentials.utils;

import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

public interface CommandNodeWithPermission {
	void serveressential_setPermission(@Nullable Identifier node);

	@Nullable Identifier serveressential_getPermission();

	void serveressential_setPermissionSource(CommandNodeWithPermission source);
}
