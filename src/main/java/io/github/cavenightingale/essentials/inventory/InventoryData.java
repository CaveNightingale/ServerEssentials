package io.github.cavenightingale.essentials.inventory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntUnaryOperator;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtException;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.ReportedNbtException;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

public final class InventoryData {
	static final int SIZE = 36;
	static final int INVENTORY_START = 9;
	static final int MENU_SIZE = INVENTORY_START + SIZE;
	static final String ITEMS = "Inventory";
	static final String ITEM = "item";
	static final String CHANGES = "changes";

	public record SlotChange(int slot, ItemStack before, ItemStack after) {
		public int added() {
			return this.after.getCount() - this.before.getCount();
		}
	}

	public record MenuContents(List<ItemStack> items, Set<Integer> lockedSlots) {
		private void decode(int slot, DataResult<ItemStack> item) {
			item.result().ifPresentOrElse(stack -> this.items.set(slot, stack), () -> this.lockedSlots.add(slot));
		}
	}

	private final MinecraftServer server;

	public InventoryData(MinecraftServer server) {
		this.server = server;
	}

	public CompoundTag load(UUID player) throws IOException {
		Path file = this.path(player);
		CompoundTag tag = read(file);
		int version = NbtUtils.getDataVersion(tag);
		return NbtUtils.addDataVersion(DataFixTypes.PLAYER.updateToCurrentVersion(this.server.getFixerUpper(), tag, version),
				Math.max(version, SharedConstants.getCurrentVersion().dataVersion().version()));
	}

	private static CompoundTag read(Path file) throws IOException {
		try {
			return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
		} catch (NbtException | ReportedNbtException e) {
			throw new IOException("Invalid player data in " + file, e);
		}
	}

	public void save(UUID player, CompoundTag tag) throws IOException {
		Path target = this.path(player);
		Path temporary = Files.createTempFile(target.getParent(), player + "-inventory-", ".tmp");
		try {
			NbtIo.writeCompressed(tag, temporary);
			Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException | RuntimeException e) {
			try {
				Files.deleteIfExists(temporary);
			} catch (IOException cleanup) {
				e.addSuppressed(cleanup);
			}
			throw e;
		}
	}

	private Path path(UUID player) {
		return this.server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player + ".dat");
	}

	public Optional<List<ItemStack>> items(CompoundTag tag) {
		List<ItemStack> result = new ArrayList<>(Collections.nCopies(SIZE, ItemStack.EMPTY));
		Tag items = tag.get(ITEMS);
		if (items != null) {
			Optional<List<ItemStackWithSlot>> decoded = ItemStackWithSlot.CODEC.listOf().parse(this.ops(), items).result();
			if (decoded.isEmpty()) {
				return Optional.empty();
			}
			for (ItemStackWithSlot entry : decoded.get()) {
				int slot = entry.slot();
				if (slot < 0 || slot >= SIZE || !result.get(slot).isEmpty()) {
					return Optional.empty();
				}
				result.set(slot, entry.stack());
			}
		}
		return Optional.of(result);
	}

	public void putItems(CompoundTag tag, List<ItemStack> items) {
		List<ItemStackWithSlot> entries = new ArrayList<>();
		for (int slot = 0; slot < SIZE; slot++) {
			ItemStack stack = items.get(slot);
			if (!stack.isEmpty()) {
				entries.add(new ItemStackWithSlot(slot, stack));
			}
		}
		tag.put(ITEMS, ItemStackWithSlot.CODEC.listOf().encodeStart(this.ops(), entries).getOrThrow());
	}

	public static EquipmentSlot equipmentSlot(int menuSlot) {
		return switch (menuSlot) {
			case 1 -> EquipmentSlot.HEAD;
			case 2 -> EquipmentSlot.CHEST;
			case 3 -> EquipmentSlot.LEGS;
			case 4 -> EquipmentSlot.FEET;
			case 7 -> EquipmentSlot.OFFHAND;
			default -> null;
		};
	}

	// The display swaps the first and last rows while keeping the protocol slot indices unchanged.
	public static int protocolSlot(int displaySlot) {
		if (displaySlot < INVENTORY_START) {
			return displaySlot + SIZE;
		}
		if (displaySlot >= SIZE) {
			return displaySlot - SIZE;
		}
		return displaySlot;
	}

	public static int slotLimit(int slot, ItemStack stack) {
		EquipmentSlot equipment = equipmentSlot(slot);
		return equipment != null && equipment != EquipmentSlot.OFFHAND ? 1 : stack.getMaxStackSize();
	}

	public Optional<EntityEquipment> equipment(CompoundTag tag) {
		Tag equipment = tag.get(LivingEntity.TAG_EQUIPMENT);
		return equipment == null ? Optional.of(new EntityEquipment()) : EntityEquipment.CODEC.parse(this.ops(), equipment).result();
	}

	public void putEquipment(CompoundTag tag, EntityEquipment equipment) {
		tag.put(LivingEntity.TAG_EQUIPMENT, EntityEquipment.CODEC.encodeStart(this.ops(), equipment).getOrThrow());
	}

	public Optional<MenuContents> menuContents(CompoundTag tag) {
		MenuContents contents = new MenuContents(new ArrayList<>(Collections.nCopies(MENU_SIZE, ItemStack.EMPTY)), new HashSet<>());
		DynamicOps<Tag> ops = this.ops();
		Tag equipmentTag = tag.get(LivingEntity.TAG_EQUIPMENT);
		if (equipmentTag instanceof CompoundTag equipment) {
			for (int slot = 0; slot < INVENTORY_START; slot++) {
				EquipmentSlot equipmentSlot = equipmentSlot(slot);
				Tag item = equipmentSlot == null ? null : equipment.get(equipmentSlot.getSerializedName());
				if (item != null) {
					contents.decode(slot, ItemStack.CODEC.parse(ops, item));
				}
			}
		} else if (equipmentTag != null) {
			return Optional.empty();
		}
		Tag itemsTag = tag.get(ITEMS);
		if (itemsTag instanceof ListTag items) {
			Set<Integer> seen = new HashSet<>();
			for (Tag item : items) {
				int slot = item instanceof CompoundTag entry ? entry.getIntOr("Slot", 0) : -1;
				if (slot < 0 || slot >= SIZE || !seen.add(slot)) {
					return Optional.empty();
				}
				contents.decode(slot + INVENTORY_START, ItemStackWithSlot.CODEC.parse(ops, item).map(ItemStackWithSlot::stack));
			}
		} else if (itemsTag != null) {
			return Optional.empty();
		}
		return Optional.of(contents);
	}

	public static void putSnapshot(CompoundTag response, CompoundTag save) {
		for (String key : List.of(ITEMS, LivingEntity.TAG_EQUIPMENT)) {
			Tag value = save.get(key);
			if (value != null) {
				response.put(key, value.copy());
			}
		}
	}

	public Optional<ItemStack> item(CompoundTag tag, String key) {
		Tag item = tag.get(key);
		return item == null ? Optional.of(ItemStack.EMPTY) : ItemStack.CODEC.parse(this.ops(), item).result();
	}

	public void putItem(CompoundTag tag, String key, ItemStack item) {
		if (item.isEmpty()) {
			tag.remove(key);
		} else {
			tag.put(key, ItemStack.CODEC.encodeStart(this.ops(), item).getOrThrow());
		}
	}

	private DynamicOps<Tag> ops() {
		return this.server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
	}

	public static ItemStack insert(List<ItemStack> items, ItemStack stack) {
		return insert(items, stack, slot -> slot);
	}

	private static ItemStack insert(List<ItemStack> items, ItemStack stack, IntUnaryOperator slotOrder) {
		int remaining = stack.getCount();
		for (int index = 0; index < items.size() && remaining > 0; index++) {
			int slot = slotOrder.applyAsInt(index);
			ItemStack current = items.get(slot);
			if (!current.isEmpty() && ItemStack.isSameItemSameComponents(current, stack)) {
				int moved = Math.clamp(current.getMaxStackSize() - current.getCount(), 0, remaining);
				if (moved > 0) {
					items.set(slot, current.copyWithCount(current.getCount() + moved));
					remaining -= moved;
				}
			}
		}
		for (int index = 0; index < items.size() && remaining > 0; index++) {
			int slot = slotOrder.applyAsInt(index);
			if (items.get(slot).isEmpty()) {
				int moved = Math.min(remaining, stack.getMaxStackSize());
				items.set(slot, stack.copyWithCount(moved));
				remaining -= moved;
			}
		}
		return stack.copyWithCount(remaining);
	}

	public static ItemStack insertFromBottomRight(List<ItemStack> items, ItemStack stack) {
		// The vanilla container menu adds the hotbar after the main inventory, then quick-move scans backwards.
		return insert(items, stack, index -> Math.floorMod(Inventory.SELECTION_SIZE - 1 - index, items.size()));
	}
}
