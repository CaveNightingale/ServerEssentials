package io.github.cavenightingale.essentials.utils;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.jetbrains.annotations.Nullable;

import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.minecraft.resources.Identifier;

public final class PermissionNodes {
	private static final Map<Identifier, PermissionNode<Boolean>> NODES = new ConcurrentHashMap<>();

	private PermissionNodes() {}

	public static PermissionNode<Boolean> of(Identifier permission) {
		return NODES.computeIfAbsent(permission, PermissionNode::of);
	}

	public static @Nullable Identifier parse(String permission) {
		int separator = permission.indexOf(':');
		if (separator <= 0 || separator == permission.length() - 1) {
			return null;
		}
		return Identifier.tryParse(permission);
	}
}
