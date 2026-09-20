package io.github.cavenightingale.essentials.utils;

import net.minecraft.server.level.ServerPlayer;

public interface PlayerData {
	boolean isServerEssentials_afk();
	void setServerEssentials_afk(boolean serverEssentials_afk);
	SavablePlayerData getSavable();
	static PlayerData get(ServerPlayer entity) {
		return (PlayerData) entity.connection;
	}
}
