package io.github.cavenightingale.essentials.inventory;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import static io.github.cavenightingale.essentials.inventory.InventoryData.MENU_SIZE;
import static io.github.cavenightingale.essentials.inventory.InventoryData.MenuContents;
import static io.github.cavenightingale.essentials.inventory.InventoryData.SIZE;
import static io.github.cavenightingale.essentials.inventory.InventoryData.SlotChange;
import static io.github.cavenightingale.essentials.inventory.InventoryData.protocolSlot;

public final class RemoteInventoryContainer extends SimpleContainer {
	private final RemoteInventorySession session;
	private final Player viewer;
	private final Set<Integer> lockedSlots;

	public RemoteInventoryContainer(RemoteInventorySession session, Player viewer, MenuContents contents, InventoryAppearance appearance) {
		super(MENU_SIZE);
		this.session = session;
		this.viewer = viewer;
		this.lockedSlots = Set.copyOf(contents.lockedSlots());
		for (int slot = 0; slot < MENU_SIZE; slot++) {
			int remoteSlot = protocolSlot(slot);
			this.setItem(slot, this.lockedSlots.contains(remoteSlot) ? appearance.unknownItem().copy() : contents.items().get(remoteSlot));
		}
		appearance.decorations().forEach((slot, item) -> this.setItem(protocolSlot(slot), item));
	}

	public boolean canAccess(int slot) {
		int remoteSlot = protocolSlot(slot);
		return slot >= 0 && slot < MENU_SIZE && (slot < SIZE || InventoryData.equipmentSlot(remoteSlot) != null)
				&& !this.lockedSlots.contains(remoteSlot);
	}

	@Override
	public boolean canPlaceItem(int slot, ItemStack stack) {
		EquipmentSlot equipment = InventoryData.equipmentSlot(protocolSlot(slot));
		return this.canAccess(slot) && (equipment == null || equipment == EquipmentSlot.OFFHAND
				|| this.viewer.isEquippableInSlot(stack, equipment));
	}

	public List<SlotChange> planDeposit(ItemStack stack) {
		List<Integer> available = new ArrayList<>(SIZE);
		List<ItemStack> planned = new ArrayList<>(SIZE);
		for (int slot = 0; slot < SIZE; slot++) {
			if (this.canAccess(slot)) {
				available.add(slot);
				planned.add(this.getItem(slot));
			}
		}
		InventoryData.insert(planned, stack);
		List<SlotChange> changes = new ArrayList<>();
		for (int index = 0; index < available.size(); index++) {
			int slot = available.get(index);
			ItemStack before = this.getItem(slot);
			ItemStack after = planned.get(index);
			if (!ItemStack.matches(before, after)) {
				changes.add(new SlotChange(slot, before, after));
			}
		}
		return changes;
	}

	@Override
	public void stopOpen(ContainerUser user) {
		this.session.removed();
	}
}
