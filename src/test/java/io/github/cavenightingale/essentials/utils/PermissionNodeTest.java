package io.github.cavenightingale.essentials.utils;

import java.util.UUID;

import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionEvents;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.PermissionLevel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public final class PermissionNodeTest {
	public PermissionNodeTest() {}

	@Test
	public void preservesExplicitIdentifiersWithoutMergingNodes() {
		assertEquals(Identifier.fromNamespaceAndPath("mymod", "_group/node_"),
				PermissionNodes.parse("mymod:_group/node_"));
		assertNotEquals(PermissionNodes.parse("example:read"), PermissionNodes.parse("example:_read"));
	}

	@Test
	public void rejectsLegacyAndMalformedIdentifiers() {
		for (String invalid : new String[] {"serveressentials.tasks.moderate", "nil", "", "foo:", ":bar",
				"foo:bar:baz", "foo:Node Name!", " foo:bar"}) {
			assertNull(PermissionNodes.parse(invalid), invalid);
		}
	}

	@Test
	public void forwardsChecksToPermissionProviders() {
		PermissionEvents.ON_REQUEST.register(new PermissionEvents.OnRequest() {
			@Override
			public <T> T handlePermissionRequest(PermissionContext context, PermissionNode<T> node) {
				return node.key().equals(Identifier.fromNamespaceAndPath("serveressentials", "test_node"))
						? node.cast(true)
						: null;
			}
		});
		PermissionContext context = PermissionContext.create(UUID.randomUUID(), PermissionContext.Type.OTHER, PermissionLevel.OWNERS);
		assertTrue(context.checkPermission(PermissionNodes.of(Identifier.parse("serveressentials:test_node")), false));
		assertFalse(context.checkPermission(PermissionNodes.of(Identifier.parse("serveressentials:other")), false));
	}
}
