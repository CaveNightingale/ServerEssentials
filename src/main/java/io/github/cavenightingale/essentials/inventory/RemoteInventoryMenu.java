package io.github.cavenightingale.essentials.inventory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import static io.github.cavenightingale.essentials.inventory.InventoryData.MENU_SIZE;

public final class RemoteInventoryMenu extends ChestMenu {
	private static final int MAX_QUEUED_CLICKS = 64;

	private final RemoteInventorySession session;
	private final RemoteInventoryContainer remote;
	private final Deque<Click> queuedClicks = new ArrayDeque<>();
	private final Set<Integer> dragSlots = new LinkedHashSet<>();
	private int dragType = -1;
	private boolean droppedClicks;

	private record Click(int index, int button, ContainerInput action) {}

	public RemoteInventoryMenu(int id, Inventory inventory, RemoteInventorySession session, RemoteInventoryContainer remote) {
		super(MenuType.GENERIC_9x5, id, inventory, remote, 5);
		this.session = session;
		this.remote = remote;
	}

	@Override
	public void clicked(int index, int button, ContainerInput action, Player player) {
		if (this.session.transferring()) {
			if (this.queuedClicks.size() >= MAX_QUEUED_CLICKS) {
				this.queuedClicks.clear();
				this.droppedClicks = true;
			}
			if (!this.droppedClicks) {
				this.queuedClicks.addLast(new Click(index, button, action));
			}
			return;
		}
		this.applyClick(index, button, action, player);
	}

	private void applyClick(int index, int button, ContainerInput action, Player player) {
		if (action == ContainerInput.QUICK_CRAFT) {
			this.drag(index, button, player);
			return;
		}
		this.resetQuickCraft();
		this.clearDrag();
		if (action == ContainerInput.PICKUP_ALL && index >= 0 && index < this.slots.size()) {
			this.collectMatching(index, button, player);
		} else if (action == ContainerInput.QUICK_MOVE && index >= 0 && index < this.slots.size()) {
			if (index >= MENU_SIZE || this.remote.canAccess(index)) {
				this.shiftClick(index, player);
			}
		} else if (index >= 0 && index < MENU_SIZE) {
			if (action == ContainerInput.PICKUP && (button == 0 || button == 1)
					&& this.remote.canAccess(index)) {
				this.clickRemote(index, button == 1);
			}
		} else {
			super.clicked(index, button, action, player);
		}
	}

	private void collectMatching(int index, int button, Player player) {
		ItemStack carried = this.getCarried();
		Slot clicked = this.getSlot(index);
		if (carried.isEmpty() || (clicked.hasItem() && clicked.mayPickup(player))) {
			return;
		}

		int room = carried.getMaxStackSize() - carried.getCount();
		int start = button == 0 ? 0 : this.slots.size() - 1;
		int step = button == 0 ? 1 : -1;
		Set<Integer> selected = new HashSet<>();
		List<InventoryData.SlotChange> remote = new ArrayList<>();
		List<InventoryData.SlotChange> local = new ArrayList<>();
		for (int pass = 0; pass < 2 && room > 0; pass++) {
			for (int i = start; i >= 0 && i < this.slots.size() && room > 0; i += step) {
				Slot slot = this.getSlot(i);
				ItemStack stack = slot.getItem();
				boolean isRemote = i < MENU_SIZE;
				if (selected.contains(i) || stack.isEmpty() || !canItemQuickReplace(slot, carried, true) || !slot.mayPickup(player)
						|| (pass == 0 && stack.getCount() == stack.getMaxStackSize())
						|| (isRemote && !this.remote.canAccess(i))) {
					continue;
				}
				int count = Math.min(room, stack.getCount());
				if (isRemote && !this.session.allowsWithdrawal(stack.copyWithCount(count))) {
					continue;
				}
				(isRemote ? remote : local).add(new InventoryData.SlotChange(
						isRemote ? i : slot.getContainerSlot(), stack.copy(), stack.copyWithCount(stack.getCount() - count)));
				selected.add(i);
				room -= count;
			}
		}
		this.session.collect(carried, remote, local);
	}

	private void drag(int index, int button, Player player) {
		int type = getQuickcraftType(button);
		switch (getQuickcraftHeader(button)) {
			case 0 -> {
				this.clearDrag();
				if (!this.getCarried().isEmpty() && isValidQuickcraftType(type, player)) {
					this.dragType = type;
				}
				super.clicked(index, button, ContainerInput.QUICK_CRAFT, player);
			}
			case 1 -> {
				if (this.dragType != type || index < 0 || index >= this.slots.size()) {
					this.resetQuickCraft();
					this.clearDrag();
					return;
				}
				Slot slot = this.getSlot(index);
				ItemStack carried = this.getCarried();
				if (canItemQuickReplace(slot, carried, true) && slot.mayPlace(carried)
						&& (type == 2 || carried.getCount() > this.dragSlots.size())
						&& (index >= MENU_SIZE || (type != 2 && this.remote.canPlaceItem(index, carried)))) {
					this.dragSlots.add(index);
				}
				if (index >= MENU_SIZE) {
					super.clicked(index, button, ContainerInput.QUICK_CRAFT, player);
				}
			}
			case 2 -> {
				if (type != this.dragType) {
					this.resetQuickCraft();
				} else if (this.dragSlots.stream().anyMatch(slot -> slot < MENU_SIZE)) {
					this.resetQuickCraft();
					this.distributeDrag(type);
				} else {
					super.clicked(index, button, ContainerInput.QUICK_CRAFT, player);
				}
				this.clearDrag();
			}
			default -> {
				this.resetQuickCraft();
				this.clearDrag();
			}
		}
	}

	private void clearDrag() {
		this.dragSlots.clear();
		this.dragType = -1;
	}

	private void distributeDrag(int type) {
		ItemStack carried = this.getCarried();
		if (carried.isEmpty()) {
			return;
		}
		int quantity = getQuickCraftPlaceCount(this.dragSlots.size(), type, carried);
		List<InventoryData.SlotChange> remote = new ArrayList<>();
		List<InventoryData.SlotChange> local = new ArrayList<>();
		for (int index : this.dragSlots) {
			Slot slot = this.getSlot(index);
			boolean isRemote = index < MENU_SIZE;
			if (!canItemQuickReplace(slot, carried, true) || !slot.mayPlace(carried)
					|| isRemote && !this.remote.canPlaceItem(index, carried)) {
				continue;
			}
			int max = isRemote ? InventoryData.slotLimit(InventoryData.protocolSlot(index), carried) : slot.getMaxStackSize(carried);
			ItemStack before = slot.getItem();
			int count = Math.min(Math.min(carried.getMaxStackSize(), max), before.getCount() + quantity);
			if (count > before.getCount()) {
				(isRemote ? remote : local).add(new InventoryData.SlotChange(
						isRemote ? index : slot.getContainerSlot(), before.copy(), carried.copyWithCount(count)));
			}
		}
		this.session.distribute(carried, remote, local);
	}

	@Override
	public boolean canDragTo(Slot slot) {
		return slot.index >= MENU_SIZE;
	}

	@Override
	public boolean canTakeItemForPickAll(ItemStack carried, Slot slot) {
		return slot.index >= MENU_SIZE;
	}

	@Override
	public void broadcastChanges() {
		if (!this.session.transferring()) {
			super.broadcastChanges();
		}
	}

	@Override
	public void broadcastFullState() {
		if (!this.session.transferring()) {
			super.broadcastFullState();
		}
	}

	public void finishTransfer(Player player, boolean accepted) {
		if (!accepted || this.droppedClicks) {
			this.queuedClicks.clear();
			this.droppedClicks = false;
			this.resetQuickCraft();
			this.clearDrag();
		} else {
			while (!this.session.transferring() && !this.queuedClicks.isEmpty() && player.containerMenu == this) {
				Click click = this.queuedClicks.removeFirst();
				this.applyClick(click.index(), click.button(), click.action(), player);
			}
		}
		// The packet handler has recorded the client's slot and cursor predictions.
		this.broadcastChanges();
	}

	private void shiftClick(int index, Player player) {
		Slot slot = this.getSlot(index);
		ItemStack stack = slot.getItem();
		if (stack.isEmpty()) {
			return;
		}
		if (index >= MENU_SIZE) {
			this.session.deposit(slot.getContainerSlot(), stack, this.remote.planDeposit(stack));
		} else {
			List<ItemStack> local = new ArrayList<>(player.getInventory().getNonEquipmentItems());
			ItemStack remaining = InventoryData.insertFromBottomRight(local, stack);
			this.session.replace(index, stack, remaining, ItemStack.EMPTY, stack.copyWithCount(stack.getCount() - remaining.getCount()), false);
		}
	}

	private void clickRemote(int slot, boolean rightClick) {
		ItemStack remote = this.getSlot(slot).getItem();
		ItemStack carried = this.getCarried();
		if (carried.isEmpty()) {
			int quantity = rightClick ? (remote.getCount() + 1) / 2 : remote.getCount();
			this.session.replace(slot, remote, remote.copyWithCount(remote.getCount() - quantity),
					ItemStack.EMPTY, remote.copyWithCount(quantity), true);
			return;
		}

		if (!this.remote.canPlaceItem(slot, carried)) {
			return;
		}
		int limit = InventoryData.slotLimit(InventoryData.protocolSlot(slot), carried);
		if (remote.isEmpty() || ItemStack.isSameItemSameComponents(remote, carried)) {
			int quantity = Math.clamp(limit - remote.getCount(), 0, rightClick ? 1 : carried.getCount());
			this.session.replace(slot, remote, carried.copyWithCount(remote.getCount() + quantity),
					carried.copyWithCount(quantity), ItemStack.EMPTY, true);
		} else if (carried.getCount() <= limit) {
			this.session.replace(slot, remote, carried, carried, remote, true);
		}
	}

	@Override
	public ItemStack quickMoveStack(Player player, int slot) {
		return ItemStack.EMPTY;
	}

	public void applyRemoteChanges(List<InventoryData.SlotChange> changes) {
		for (InventoryData.SlotChange change : changes) {
			this.remote.setItem(change.slot(), change.after());
		}
	}
}
