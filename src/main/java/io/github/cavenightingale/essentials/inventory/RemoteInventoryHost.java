package io.github.cavenightingale.essentials.inventory;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import io.github.cavenightingale.essentials.Essentials;
import io.github.cavenightingale.essentials.misc.PlayerLoginReservations;
import io.github.cavenightingale.essentials.rcon.BetterRconClient;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import static io.github.cavenightingale.essentials.inventory.InventoryData.*;

public final class RemoteInventoryHost {
	private final MinecraftServer server;
	private final InventoryData data;
	private final PlayerLoginReservations reservations;
	private final Map<BetterRconClient, Session> sessions = new HashMap<>();
	private boolean stopping;

	private static final class Session {
		private UUID player;
	}

	public RemoteInventoryHost(MinecraftServer server, InventoryData data) {
		this.server = server;
		this.data = data;
		this.reservations = PlayerLoginReservations.forServer(server);
	}

	public void handle(BetterRconClient connection, int id, CompoundTag request) {
		Session session = this.sessions.computeIfAbsent(connection, ignored -> new Session());
		try {
			String operation = request.getStringOr("op", "");
			switch (operation) {
				case "open" -> this.open(connection, id, session, request.getStringOr("player", ""));
				case "set_slots", "rollback_slots" -> this.saveSlots(connection, id, session, request, operation.equals("rollback_slots"));
				case "keepalive" -> connection.sendInventory(id, message("accepted", ""));
				default -> connection.sendInventory(id, message("rejected", "Invalid inventory request"));
			}
		} catch (NoSuchFileException e) {
			connection.sendInventory(id, message("rejected", "The player has no saved inventory on this server"));
		} catch (IOException e) {
			Essentials.LOGGER.warn("Could not process BetterRCON inventory request", e);
			connection.sendInventory(id, message("rejected", "The remote player inventory could not be accessed"));
		}
	}

	private void open(BetterRconClient connection, int id, Session session, String playerId) throws IOException {
		if (this.stopping || session.player != null) {
			connection.sendInventory(id, message("rejected", "This inventory session cannot be opened"));
			return;
		}
		UUID player;
		try {
			player = UUID.fromString(playerId);
		} catch (IllegalArgumentException e) {
			connection.sendInventory(id, message("rejected", "Invalid player UUID"));
			return;
		}
		if (this.server.getPlayerList().getPlayer(player) != null || !this.reservations.tryOpenInventory(player)) {
			connection.sendInventory(id, message("rejected", "You are online, joining, or your remote inventory is already open"));
			return;
		}
		try {
			CompoundTag save = this.data.load(player);
			if (this.data.items(save).isEmpty() || this.data.equipment(save).isEmpty()) {
				connection.sendInventory(id, message("rejected", "The remote player inventory data is invalid"));
				return;
			}
			CompoundTag response = message("accepted", "");
			putSnapshot(response, save);
			byte[] packet = BetterRconClient.inventoryPacket(id, response);
			session.player = player;
			connection.sendInventory(packet);
		} finally {
			if (session.player == null) {
				this.reservations.closeInventory(player);
			}
		}
	}

	private void saveSlots(BetterRconClient connection, int id, Session session, CompoundTag request, boolean rollback) throws IOException {
		if (session.player == null || (this.stopping && !rollback)) {
			connection.sendInventory(id, message("rejected", "The remote inventory is closed"));
			return;
		}
		if (!(request.get(CHANGES) instanceof ListTag changes) || changes.isEmpty() || changes.size() > MENU_SIZE) {
			connection.sendInventory(id, message("rejected", "Invalid inventory slot update"));
			return;
		}
		CompoundTag save = this.data.load(session.player);
		List<ItemStack> items = this.data.items(save).orElse(null);
		EntityEquipment equipment = this.data.equipment(save).orElse(null);
		if (items == null || equipment == null) {
			connection.sendInventory(id, message("rejected", "The remote player inventory data is invalid"));
			return;
		}
		Set<Integer> seen = new HashSet<>();
		for (Tag tag : changes) {
			if (!(tag instanceof CompoundTag change) || !seen.add(change.getIntOr("slot", -1))) {
				connection.sendInventory(id, message("rejected", "Invalid inventory slot update"));
				return;
			}
			int slot = change.getIntOr("slot", -1);
			ItemStack item = this.data.item(change, ITEM).orElse(null);
			if (item == null) {
				connection.sendInventory(id, message("rejected", "The remote server does not recognize the item or its components"));
				return;
			}
			EquipmentSlot equipmentSlot = equipmentSlot(slot);
			if (equipmentSlot != null) {
				equipment.set(equipmentSlot, item);
			} else if (slot >= INVENTORY_START && slot < MENU_SIZE) {
				items.set(slot - INVENTORY_START, item);
			} else {
				connection.sendInventory(id, message("rejected", "Invalid inventory slot update"));
				return;
			}
		}
		this.data.putItems(save, items);
		this.data.putEquipment(save, equipment);
		this.data.save(session.player, save);
		connection.sendInventory(id, message("accepted", ""));
	}

	public void beginShutdown() {
		this.stopping = true;
		this.sessions.keySet().forEach(connection ->
				connection.sendInventory(0, message("revoked", "The remote server is shutting down")));
	}

	public void disconnected(BetterRconClient connection) {
		Session session = this.sessions.remove(connection);
		if (session != null && session.player != null) {
			this.reservations.closeInventory(session.player);
		}
	}

	private static CompoundTag message(String status, String reason) {
		CompoundTag tag = new CompoundTag();
		tag.putString("status", status);
		if (!reason.isEmpty()) {
			tag.putString("message", reason);
		}
		return tag;
	}
}
