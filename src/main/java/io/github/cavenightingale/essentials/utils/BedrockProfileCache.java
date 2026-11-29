package io.github.cavenightingale.essentials.utils;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.players.NameAndId;

public class BedrockProfileCache {
	private static final ExecutorService SAVE_EXECUTOR = Executors.newSingleThreadExecutor(
			Thread.ofPlatform().daemon(true).name("ServerEssentials-BedrockCache").factory());
	public static final BedrockProfileCache cache = Config.load(BedrockProfileCache.class, "bedrock-profiles");

	// Only the server thread accesses the live cache; the writer receives immutable copies.
	private final Map<UUID, String> profiles = new HashMap<>();
	private transient CompletableFuture<Void> pendingSave = CompletableFuture.completedFuture(null);

	private record Snapshot(Map<UUID, String> profiles) {}

	public static void register() {
		// Initialize the cache during mod startup, not during the first login.
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> cache.flush());
	}

	public void remember(UUID uuid, String name) {
		if (uuid.getMostSignificantBits() != 0 || name.equals(profiles.get(uuid))) {
			return;
		}
		profiles.entrySet().removeIf(entry -> entry.getValue().equalsIgnoreCase(name));
		profiles.put(uuid, name);
		Map<UUID, String> snapshot = Map.copyOf(profiles);
		pendingSave = CompletableFuture.runAsync(() -> saveSnapshot(snapshot), SAVE_EXECUTOR);
	}

	protected void saveSnapshot(Map<UUID, String> snapshot) {
		Config.save(new Snapshot(snapshot), "bedrock-profiles");
	}

	public void flush() {
		pendingSave.join();
	}

	public NameAndId get(UUID uuid) {
		String name = profiles.get(uuid);
		return name == null ? null : new NameAndId(uuid, name);
	}

	public NameAndId get(String identifier, String prefix) {
		for (Map.Entry<UUID, String> entry : profiles.entrySet()) {
			String name = entry.getValue();
			if (name.startsWith(prefix) && name.substring(prefix.length()).equalsIgnoreCase(identifier)) {
				return new NameAndId(entry.getKey(), name);
			}
		}
		return null;
	}
}
