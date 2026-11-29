package io.github.cavenightingale.essentials.inventory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.cavenightingale.essentials.compat.MinecraftCompat;
import io.github.cavenightingale.essentials.rcon.BetterRconPear;
import io.github.cavenightingale.essentials.rcon.InventoryRconConnection;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.arguments.item.ItemPredicateArgument;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;

import static io.github.cavenightingale.essentials.inventory.InventoryData.CHANGES;
import static io.github.cavenightingale.essentials.inventory.InventoryData.ITEM;
import static io.github.cavenightingale.essentials.inventory.InventoryData.MenuContents;
import static io.github.cavenightingale.essentials.inventory.InventoryData.SlotChange;
import static io.github.cavenightingale.essentials.inventory.ServerInventories.sendFeedback;

public final class RemoteInventorySession {
	private static final long RESPONSE_TIMEOUT_MS = 10_000;
	private static final long KEEPALIVE_INTERVAL_MS = 5_000;

	private enum Request { OPEN, MOVE, ROLLBACK }

	private record Move(ItemStack deposit, ItemStack withdrawal, boolean cursor, List<SlotChange> localChanges) {
		private Move(ItemStack deposit, ItemStack withdrawal, boolean cursor) {
			this(deposit, withdrawal, cursor, List.of());
		}
	}

	private record Rules(List<ItemPredicateArgument.Result> in, List<ItemPredicateArgument.Result> out, boolean recursive) {
		private boolean allows(ItemStack stack, boolean deposit) {
			return this.matches(stack, deposit ? this.in : this.out);
		}

		private boolean matches(ItemStack stack, List<ItemPredicateArgument.Result> predicates) {
			if (predicates.stream().noneMatch(predicate -> predicate.test(stack))) {
				return false;
			}
			if (!this.recursive) {
				return true;
			}
			ItemContainerContents container = stack.get(DataComponents.CONTAINER);
			BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
			return (container == null || container.nonEmptyItemCopyStream().allMatch(item -> this.matches(item, predicates)))
					&& (bundle == null || bundle.items().stream().map(ItemStackTemplate::create)
							.allMatch(item -> this.matches(item, predicates)));
		}
	}

	private final ServerInventories inventories;
	private final InventoryData data;
	private final ServerPlayer player;
	private final String name;
	private final BetterRconPear peer;
	private final Rules rules;
	private final InventoryAppearance appearance;
	private final AbstractContainerMenu initialMenu;
	private final InventoryRconConnection connection;
	private RemoteInventoryMenu menu;
	private Request pending = Request.OPEN;
	private Move move;
	private List<SlotChange> remoteChanges = List.of();
	private int requestId = 1;
	private int lastRequestId = 1;
	private int cancelledMoveId;
	private int pingId;
	private long deadline = Util.getMillis() + RESPONSE_TIMEOUT_MS;
	private long pingDeadline;
	private long keepaliveAt;
	private boolean closing;

	public RemoteInventorySession(ServerInventories inventories, InventoryData data, ServerPlayer player, String name,
			BetterRconPear peer, CommandBuildContext context) throws CommandSyntaxException {
		this.inventories = inventories;
		this.data = data;
		this.player = player;
		this.name = name;
		this.peer = peer;
		ItemPredicateArgument argument = ItemPredicateArgument.itemPredicate(context);
		this.rules = new Rules(parse(argument, peer.inventory().in()), parse(argument, peer.inventory().out()), peer.inventory().recursive());
		this.appearance = InventoryAppearance.create(name, peer.inventory(), context);
		this.initialMenu = player.containerMenu;
		this.connection = new InventoryRconConnection(inventories::dispatch, peer, this::response, this::disconnected);
	}

	public boolean open() {
		CompoundTag packet = request("open");
		packet.putString("player", this.playerId().toString());
		try {
			this.connection.start(this.requestId, packet);
			return true;
		} catch (IOException e) {
			this.finish();
			sendFeedback(this.player, e.getMessage());
			return false;
		}
	}

	public UUID playerId() {
		return this.player.getUUID();
	}

	public boolean isFor(ServerPlayer player) {
		return this.player == player;
	}

	public boolean canReuse(String name) {
		return !this.closing && this.name.equals(name) && this.allowed();
	}

	private void crash(String reason, Throwable cause) {
		String request = this.pending == null ? "KEEPALIVE" : this.pending.name();
		int id = this.pending == null ? this.pingId : this.requestId;
		this.finish();
		this.inventories.recordCrash(new IllegalStateException(
				"Missing or invalid remote inventory reply from " + this.name + " for " + this.playerId()
						+ " (request " + id + ", " + request + "): " + reason, cause));
	}

	private boolean allowed() {
		return Objects.equals(this.peer, ServerInventories.peers().get(this.name));
	}

	public boolean transferring() {
		return this.pending == Request.MOVE;
	}

	public void deposit(int localSlot, ItemStack stack, List<SlotChange> changes) {
		int count = changes.stream().mapToInt(SlotChange::added).sum();
		this.transfer(changes, new Move(stack.copyWithCount(count), ItemStack.EMPTY, false), localSlot);
	}

	public void replace(int remoteSlot, ItemStack before, ItemStack after, ItemStack deposit, ItemStack withdrawal, boolean cursor) {
		this.transfer(List.of(new SlotChange(remoteSlot, before, after)), new Move(deposit, withdrawal, cursor), -1);
	}

	public void distribute(ItemStack carried, List<SlotChange> remote, List<SlotChange> local) {
		int total = remote.stream().mapToInt(SlotChange::added).sum() + local.stream().mapToInt(SlotChange::added).sum();
		if (total == 0 || total > carried.getCount()) {
			return;
		}
		if (remote.isEmpty()) {
			this.menu.setCarried(carried.copyWithCount(carried.getCount() - this.applyLocalChanges(local)));
			return;
		}
		if (!this.canTransfer() || remote.stream().anyMatch(change -> !this.rules.allows(carried.copyWithCount(change.added()), true))) {
			return;
		}
		this.sendMove(remote, new Move(carried.copyWithCount(total), ItemStack.EMPTY, true, List.copyOf(local)), -1);
	}

	public boolean allowsWithdrawal(ItemStack stack) {
		return this.rules.allows(stack, false);
	}

	public void collect(ItemStack carried, List<SlotChange> remote, List<SlotChange> local) {
		if (remote.isEmpty()) {
			if (!local.isEmpty()) {
				this.menu.setCarried(carried.copyWithCount(carried.getCount() - this.applyLocalChanges(local)));
			}
		} else if (this.canTransfer()) {
			int count = -remote.stream().mapToInt(SlotChange::added).sum();
			this.sendMove(remote, new Move(ItemStack.EMPTY, carried.copyWithCount(count), true, List.copyOf(local)), -1);
		}
	}

	private CompoundTag slotUpdate(List<SlotChange> changes, boolean rollback) {
		ListTag slots = new ListTag();
		for (SlotChange change : changes) {
			CompoundTag slot = new CompoundTag();
			slot.putInt("slot", InventoryData.protocolSlot(change.slot()));
			this.data.putItem(slot, ITEM, rollback ? change.before() : change.after());
			slots.add(slot);
		}
		CompoundTag packet = request(rollback ? "rollback_slots" : "set_slots");
		packet.put(CHANGES, slots);
		return packet;
	}

	private boolean canTransfer() {
		if (this.closing || this.pending != null) {
			return false;
		}
		if (!this.allowed()) {
			this.close("Remote inventory settings changed");
			return false;
		}
		return true;
	}

	private void transfer(List<SlotChange> changes, Move move, int localSlot) {
		if (!this.canTransfer() || (move.deposit().isEmpty() && move.withdrawal().isEmpty())
				|| (!move.deposit().isEmpty() && !this.rules.allows(move.deposit(), true))
				|| (!move.withdrawal().isEmpty() && !this.rules.allows(move.withdrawal(), false))) {
			return;
		}
		this.sendMove(changes, move, localSlot);
	}

	private void sendMove(List<SlotChange> changes, Move move, int localSlot) {
		try {
			this.send(Request.MOVE, this.slotUpdate(changes, false));
		} catch (IOException e) {
			this.close("Could not send the inventory request");
			return;
		}
		this.move = move;
		this.remoteChanges = List.copyOf(changes);
		if (!move.deposit().isEmpty()) {
			if (move.cursor()) {
				ItemStack carried = this.menu.getCarried();
				this.menu.setCarried(carried.copyWithCount(carried.getCount() - move.deposit().getCount()));
			} else {
				ItemStack stack = this.player.getInventory().getItem(localSlot);
				this.player.getInventory().setItem(localSlot, stack.copyWithCount(stack.getCount() - move.deposit().getCount()));
				this.player.getInventory().setChanged();
			}
		}
	}

	private void send(Request type, CompoundTag packet) throws IOException {
		int id = this.nextRequestId();
		this.connection.send(id, packet);
		this.requestId = id;
		this.pending = type;
		this.deadline = Util.getMillis() + RESPONSE_TIMEOUT_MS;
	}

	private int nextRequestId() {
		this.lastRequestId = this.lastRequestId == Integer.MAX_VALUE ? 1 : this.lastRequestId + 1;
		return this.lastRequestId;
	}

	private boolean waitingForReply() {
		return this.pending != null || this.pingId != 0;
	}

	private void response(int id, CompoundTag response) {
		if (!this.inventories.isCurrent(this)) {
			return;
		}
		String status = response.getStringOr("status", "");
		if (id == 0 && status.equals("revoked")) {
			this.close(response.getStringOr("message", "The remote inventory closed"));
			return;
		}
		if (id != 0 && id == this.pingId && (status.equals("accepted") || status.equals("rejected"))) {
			this.pingId = 0;
			this.keepaliveAt = Util.getMillis() + KEEPALIVE_INTERVAL_MS;
			if (status.equals("rejected")) {
				this.close(response.getStringOr("message", "The remote inventory closed"));
			} else if (this.closing && !this.waitingForReply()) {
				this.finish();
			}
			return;
		}
		boolean accepted = status.equals("accepted");
		boolean rejected = status.equals("rejected");
		if (id != 0 && id == this.cancelledMoveId && (accepted || rejected)) {
			this.cancelledMoveId = 0;
			return;
		}
		if (this.pending == null || id != this.requestId || (!accepted && !rejected)) {
			this.crash("Unexpected response " + id, null);
			return;
		}
		if (this.pending == Request.ROLLBACK && (!accepted || this.cancelledMoveId != 0)) {
			this.crash("Remote inventory rollback failed: " + response.getStringOr("message", "unexpected reply order"), null);
			return;
		}
		Request completed = this.pending;
		this.pending = null;
		this.keepaliveAt = Util.getMillis() + KEEPALIVE_INTERVAL_MS;
		try {
			switch (completed) {
				case OPEN -> this.opened(accepted, response);
				case MOVE -> this.moved(accepted, response);
				case ROLLBACK -> {}
			}
		} catch (RuntimeException e) {
			this.crash("Could not apply the " + completed + " response", e);
			return;
		}
		if (this.closing && !this.waitingForReply()) {
			this.finish();
		}
	}

	private void opened(boolean accepted, CompoundTag response) {
		if (!accepted) {
			this.close(response.getStringOr("message", "Could not open the remote inventory"));
			return;
		}
		if (this.closing || this.player.containerMenu != this.initialMenu || !this.allowed()) {
			this.close("");
			return;
		}
		MenuContents contents = this.data.menuContents(response).orElse(null);
		if (contents == null) {
			this.close("The remote inventory contains invalid slot data");
			return;
		}
		this.player.openMenu(new SimpleMenuProvider((id, inventory, player) -> {
			RemoteInventoryContainer remote = new RemoteInventoryContainer(this, inventory.player, contents, this.appearance);
			this.menu = new RemoteInventoryMenu(id, inventory, this, remote);
			return this.menu;
		}, this.appearance.title()));
	}

	private void moved(boolean accepted, CompoundTag response) {
		Move completed = this.move;
		this.move = null;
		this.settle(completed, accepted);
		if (accepted && !this.closing) {
			this.menu.applyRemoteChanges(this.remoteChanges);
		}
		this.remoteChanges = List.of();
		if (!accepted) {
			sendFeedback(this.player, response.getStringOr("message", "The remote inventory rejected the transfer"));
		}
		if (!this.closing) {
			this.menu.finishTransfer(this.player, accepted);
		} else {
			this.player.containerMenu.broadcastChanges();
		}
	}

	private void settle(Move completed, boolean accepted) {
		ItemStack returned = accepted ? completed.withdrawal() : completed.deposit();
		if (accepted && !completed.localChanges().isEmpty()) {
			int applied = this.applyLocalChanges(completed.localChanges());
			if (completed.deposit().isEmpty()) {
				returned = completed.withdrawal().copyWithCount(completed.withdrawal().getCount() - applied);
			} else {
				int intended = completed.localChanges().stream().mapToInt(SlotChange::added).sum();
				returned = completed.deposit().copyWithCount(intended - applied);
			}
		}
		if (!returned.isEmpty() && !this.returnToCursor(completed, returned)) {
			List<ItemStack> items = this.player.getInventory().getNonEquipmentItems();
			ItemStack remaining = accepted && !completed.cursor() && !completed.withdrawal().isEmpty()
					? InventoryData.insertFromBottomRight(items, returned) : InventoryData.insert(items, returned);
			if (!remaining.isEmpty()) {
				MinecraftCompat.drop(this.player, remaining);
			}
			this.player.getInventory().setChanged();
		}
	}

	private int applyLocalChanges(List<SlotChange> changes) {
		int applied = 0;
		for (SlotChange change : changes) {
			if (ItemStack.matches(this.player.getInventory().getItem(change.slot()), change.before())) {
				this.player.getInventory().setItem(change.slot(), change.after());
				applied += change.added();
			}
		}
		this.player.getInventory().setChanged();
		return applied;
	}

	private boolean returnToCursor(Move completed, ItemStack returned) {
		if (!completed.cursor() || this.closing) {
			return false;
		}
		ItemStack carried = this.menu.getCarried();
		int count = carried.getCount() + returned.getCount();
		if (!carried.isEmpty() && (!ItemStack.isSameItemSameComponents(carried, returned) || count > returned.getMaxStackSize())) {
			return false;
		}
		this.menu.setCarried(returned.copyWithCount(count));
		return true;
	}

	public void tick(long now) {
		if ((this.pending != null && now >= this.deadline) || (this.pingId != 0 && now >= this.pingDeadline)) {
			this.disconnected("Response timed out");
		} else if (!this.closing && !this.allowed()) {
			this.close("Remote inventory settings changed");
		} else if (!this.closing && !this.waitingForReply() && now >= this.keepaliveAt) {
			try {
				int id = this.nextRequestId();
				this.connection.send(id, request("keepalive"));
				this.pingId = id;
				this.pingDeadline = now + RESPONSE_TIMEOUT_MS;
			} catch (IOException e) {
				this.close(e.getMessage());
			}
		}
	}

	private void disconnected(String reason) {
		if (!this.inventories.isCurrent(this)) {
			return;
		}
		if (this.waitingForReply() && this.connection.authenticated()) {
			this.crash(reason, null);
		} else {
			this.finish();
			sendFeedback(this.player, reason);
		}
	}

	public void removed() {
		this.closing = true;
		if (!this.waitingForReply()) {
			this.finish();
		}
	}

	public void cancelOnDeath() {
		if (this.pending == Request.MOVE) {
			int moveId = this.requestId;
			try {
				this.send(Request.ROLLBACK, this.slotUpdate(this.remoteChanges, true));
			} catch (IOException | RuntimeException e) {
				this.crash("Could not request the inventory rollback", e);
				return;
			}
			this.cancelledMoveId = moveId;
			Move cancelled = this.move;
			this.move = null;
			this.remoteChanges = List.of();
			this.settle(cancelled, false);
		}
		this.close("");
	}

	public void close(String reason) {
		if (!this.closing) {
			this.closing = true;
			this.hide();
			sendFeedback(this.player, reason);
		}
		if (!this.waitingForReply()) {
			this.finish();
		}
	}

	private void finish() {
		this.inventories.remove(this);
		this.closing = true;
		this.connection.close();
		this.hide();
	}

	private void hide() {
		RemoteInventoryMenu current = this.menu;
		this.menu = null;
		if (current != null && this.player.containerMenu == current) {
			this.player.closeContainer();
		}
	}

	private static List<ItemPredicateArgument.Result> parse(ItemPredicateArgument argument, List<String> configured) throws CommandSyntaxException {
		if (configured == null) {
			return List.of();
		}
		List<ItemPredicateArgument.Result> results = new ArrayList<>();
		for (String entry : configured) {
			StringReader reader = new StringReader(entry == null ? "" : entry.strip());
			results.add(argument.parse(reader));
			if (reader.canRead()) {
				throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownArgument().createWithContext(reader);
			}
		}
		return List.copyOf(results);
	}

	private static CompoundTag request(String operation) {
		CompoundTag packet = new CompoundTag();
		packet.putString("op", operation);
		return packet;
	}
}
