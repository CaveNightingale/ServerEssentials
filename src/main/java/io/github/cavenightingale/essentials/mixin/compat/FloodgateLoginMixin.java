package io.github.cavenightingale.essentials.mixin.compat;

import com.mojang.authlib.GameProfile;
import io.github.cavenightingale.essentials.compat.FloodgateLogin;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ServerLoginPacketListenerImpl.class)
public abstract class FloodgateLoginMixin implements FloodgateLogin {
	@Shadow private GameProfile authenticatedProfile;
	@Unique private boolean serveressentials_sentFloodgateQuery;

	@Override
	public GameProfile serveressentials_getAuthenticatedProfile() {
		return authenticatedProfile;
	}

	@Override
	public void serveressentials_markFloodgateQuery() {
		serveressentials_sentFloodgateQuery = true;
	}

	@Override
	public boolean serveressentials_sentFloodgateQuery() {
		return serveressentials_sentFloodgateQuery;
	}
}
