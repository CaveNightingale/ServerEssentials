package io.github.cavenightingale.essentials.inventory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.cavenightingale.essentials.Essentials;
import io.github.cavenightingale.essentials.rcon.BetterRconClient;
import io.github.cavenightingale.essentials.rcon.BetterRconPear;
import io.github.cavenightingale.essentials.utils.Config;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.CrashReport;
import net.minecraft.ReportType;
import net.minecraft.ReportedException;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;

public final class ServerInventories {
	private static volatile ServerInventories active;

	private final MinecraftServer server;
	private final InventoryData data;
	private final RemoteInventoryHost host;
	private final Map<UUID, RemoteInventorySession> sessions = new HashMap<>();
	private final Set<BetterRconClient> incoming = ConcurrentHashMap.newKeySet();
	private final ConcurrentLinkedQueue<Runnable> events = new ConcurrentLinkedQueue<>();
	private boolean stopping;
	private boolean accepting = true;
	private CrashReport fatalCrash;

	private ServerInventories(MinecraftServer server) {
		this.server = server;
		this.data = new InventoryData(server);
		this.host = new RemoteInventoryHost(server, this.data);
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> active = new ServerInventories(server));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			ServerInventories inventories = get(server);
			if (inventories != null) {
				try {
					inventories.stop();
				} finally {
					active = null;
				}
			}
		});
	}

	public static ServerInventories get(MinecraftServer server) {
		ServerInventories inventories = active;
		return inventories != null && inventories.server == server ? inventories : null;
	}

	public static void tick(MinecraftServer server) {
		ServerInventories inventories = get(server);
		if (inventories != null) {
			inventories.pump();
			if (inventories.fatalCrash != null) {
				CrashReport report = inventories.fatalCrash;
				inventories.fatalCrash = null;
				throw new ReportedException(report);
			}
		}
	}

	public static Map<String, BetterRconPear> peers() {
		Map<String, BetterRconPear> peers = Config.config.adjacentServers;
		return peers == null ? Map.of() : peers;
	}

	public static List<String> inventoryPeers() {
		return peers().entrySet().stream()
				.filter(entry -> entry.getValue() != null && entry.getValue().inventory() != null)
				.map(Map.Entry::getKey)
				.sorted()
				.toList();
	}

	public int open(ServerPlayer player, String name) throws CommandSyntaxException {
		BetterRconPear peer = peers().get(name);
		if (peer == null || peer.inventory() == null) {
			sendFeedback(player, "Inventory access is disabled for " + name);
			return 0;
		}
		if (this.stopping) {
			return 0;
		}
		RemoteInventorySession previous = this.sessions.get(player.getUUID());
		if (previous != null) {
			if (previous.canReuse(name)) {
				return 1;
			}
			previous.close("");
			if (this.sessions.containsKey(player.getUUID())) {
				sendFeedback(player, "The previous inventory request is still in progress");
				return 0;
			}
		}
		CommandBuildContext context = CommandBuildContext.simple(this.server.registryAccess(), player.level().enabledFeatures());
		RemoteInventorySession session = new RemoteInventorySession(this, this.data, player, name, peer, context);
		this.sessions.put(player.getUUID(), session);
		return session.open() ? 1 : 0;
	}

	public boolean isCurrent(RemoteInventorySession session) {
		return this.sessions.get(session.playerId()) == session;
	}

	public void remove(RemoteInventorySession session) {
		this.sessions.remove(session.playerId(), session);
	}

	public void dispatch(Runnable event) {
		this.events.add(event);
	}

	public synchronized boolean acceptRemote(BetterRconClient connection) {
		return this.accepting && this.incoming.add(connection);
	}

	public void receiveRemote(BetterRconClient connection, int id, CompoundTag request) {
		this.dispatch(() -> {
			if (connection.isRunning()) {
				this.host.handle(connection, id, request);
			}
		});
	}

	public void disconnectRemote(BetterRconClient connection) {
		this.dispatch(() -> {
			this.host.disconnected(connection);
			this.incoming.remove(connection);
		});
	}

	public void closeBeforePlayerSave(ServerPlayer player) {
		RemoteInventorySession session = this.sessions.get(player.getUUID());
		if (session != null && session.isFor(player)) {
			session.close("");
			if (session.transferring()) {
				this.await(() -> !this.sessions.containsKey(player.getUUID()));
			}
		}
	}

	public void playerDying(ServerPlayer player) {
		RemoteInventorySession session = this.sessions.get(player.getUUID());
		if (session != null && session.isFor(player)) {
			session.cancelOnDeath();
		}
	}

	private void await(BooleanSupplier done) {
		// Drain inventory events even when the normal server tick has already stopped.
		do {
			this.pump();
			if (done.getAsBoolean()) {
				return;
			}
			LockSupport.parkNanos(1_000_000L);
		} while (true);
	}

	private void pump() {
		Runnable event;
		while ((event = this.events.poll()) != null) {
			event.run();
		}
		long now = Util.getMillis();
		for (RemoteInventorySession session : List.copyOf(this.sessions.values())) {
			session.tick(now);
		}
	}

	private void stop() {
		this.stopping = true;
		synchronized (this) {
			this.accepting = false;
		}
		this.host.beginShutdown();
		List.copyOf(this.sessions.values()).forEach(session -> session.close(""));
		this.await(() -> this.sessions.isEmpty() && this.incoming.isEmpty());
		if (this.fatalCrash != null) {
			Essentials.LOGGER.error("Cross-server inventory reply missing during shutdown", this.fatalCrash.getException());
			this.fatalCrash.saveToFile(this.server.getServerDirectory().resolve("crash-reports")
					.resolve("crash-" + Util.getFilenameFormattedDateTime() + "-server.txt"), ReportType.CRASH);
		}
	}

	public void recordCrash(Throwable failure) {
		CrashReport report = CrashReport.forThrowable(failure, "Cross-server inventory");
		if (this.fatalCrash == null) {
			this.fatalCrash = report;
		} else {
			this.fatalCrash.getException().addSuppressed(report.getException());
		}
	}

	public static void sendFeedback(ServerPlayer player, String message) {
		if (message != null && !message.isEmpty()) {
			player.sendSystemMessage(Component.literal(message));
		}
	}
}
