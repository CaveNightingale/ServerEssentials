package io.github.cavenightingale.essentials.compat;

import net.fabricmc.loader.api.FabricLoader;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.UUID;

public final class FloodgateSupport {
	private FloodgateSupport() {}

	public static boolean isInstalled() {
		FabricLoader loader = FabricLoader.getInstance();
		return loader.isModLoaded("floodgate-modded") || loader.isModLoaded("floodgate");
	}

	public static boolean isBedrock(UUID uuid) {
		return isInstalled() && FloodgateApi.getInstance().isFloodgatePlayer(uuid);
	}

	public static boolean transfer(UUID uuid, String host, int port) {
		return isInstalled() && FloodgateApi.getInstance().transferPlayer(uuid, host, port);
	}
}
