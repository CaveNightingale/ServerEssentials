package io.github.cavenightingale.essentials.compat;

import com.mojang.authlib.GameProfile;

public interface FloodgateLogin {
	GameProfile serveressentials_getAuthenticatedProfile();

	void serveressentials_markFloodgateQuery();

	boolean serveressentials_sentFloodgateQuery();
}
