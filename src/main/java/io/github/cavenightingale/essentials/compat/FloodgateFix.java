package io.github.cavenightingale.essentials.compat;

import io.github.cavenightingale.essentials.utils.Config;
import net.fabricmc.fabric.api.networking.v1.ServerLoginConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import one.oktw.FabricProxyLite;
import one.oktw.VelocityLib;

public final class FloodgateFix {
	private FloodgateFix() {}

	public static void register() {
		if (!Config.config.floodgateFixEnabled || !FloodgateSupport.isInstalled()
				|| !FabricLoader.getInstance().isModLoaded("fabricproxy-lite")
				|| !FabricProxyLite.config.getHackEarlySend()) {
			return;
		}
		ServerLoginConnectionEvents.QUERY_START.register((handler, server, sender, synchronizer) -> {
			FloodgateLogin login = (FloodgateLogin) handler;
			var profile = login.serveressentials_getAuthenticatedProfile();
			if (profile != null && FloodgateSupport.isBedrock(profile.id())) {
				// Floodgate calls startClientVerification directly, so the hello hook did not send.
				login.serveressentials_markFloodgateQuery();
				sender.sendPacket(VelocityLib.PLAYER_INFO_CHANNEL, VelocityLib.PLAYER_INFO_PACKET);
			}
		});
	}
}
