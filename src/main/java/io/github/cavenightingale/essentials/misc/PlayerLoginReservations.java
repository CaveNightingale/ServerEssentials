package io.github.cavenightingale.essentials.misc;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

public final class PlayerLoginReservations {
	public static final Component INVENTORY_IN_USE = Component.literal("Your inventory is open on another server. Close it before joining.");

	private static final Map<MinecraftServer, PlayerLoginReservations> SERVERS = new WeakHashMap<>();

	private final Map<UUID, Integer> joining = new HashMap<>();
	private final Set<UUID> openInventories = new HashSet<>();

	private PlayerLoginReservations() {}

	public static synchronized PlayerLoginReservations forServer(MinecraftServer server) {
		return SERVERS.computeIfAbsent(server, ignored -> new PlayerLoginReservations());
	}

	public synchronized boolean tryJoin(UUID player) {
		if (this.openInventories.contains(player)) {
			return false;
		}
		this.joining.merge(player, 1, Integer::sum);
		return true;
	}

	public synchronized void endJoin(UUID player) {
		this.joining.computeIfPresent(player, (ignored, count) -> count == 1 ? null : count - 1);
	}

	public synchronized boolean isInventoryOpen(UUID player) {
		return this.openInventories.contains(player);
	}

	public synchronized boolean tryOpenInventory(UUID player) {
		return !this.joining.containsKey(player) && this.openInventories.add(player);
	}

	public synchronized void closeInventory(UUID player) {
		this.openInventories.remove(player);
	}
}
