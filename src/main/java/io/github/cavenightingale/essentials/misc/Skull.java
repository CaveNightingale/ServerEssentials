package io.github.cavenightingale.essentials.misc;

import java.util.Collection;
import java.util.concurrent.CompletableFuture;

import org.jetbrains.annotations.Nullable;

import com.mojang.authlib.GameProfile;

import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;

public class Skull {
	static ItemStack createSkull(GameProfile profile) {
		ItemStack stack = new ItemStack(Items.PLAYER_HEAD);
		stack.set(DataComponents.PROFILE, profile.properties().isEmpty()
				? ResolvableProfile.createUnresolved(profile.id())
				: ResolvableProfile.createResolved(profile));
		return stack;
	}

	static GameProfile resolve(MinecraftServer server, GameProfile profile) {
		if (!profile.properties().isEmpty()) {
			return profile;
		}
		ServerPlayer online = server.getPlayerList().getPlayer(profile.id());
		if (online != null) {
			return online.getGameProfile();
		}
		return server.services().profileResolver().fetchById(profile.id()).orElse(profile);
	}

	public static void give(Collection<GameProfile> profiles, ServerPlayer entity, @Nullable CommandSourceStack src) {
		MinecraftServer server = entity.level().getServer();
		for(GameProfile profile : profiles) {
			GameProfile resolved = server != null ? resolve(server, profile) : profile;
			CompletableFuture.completedFuture(createSkull(resolved)).thenAccept(itemStack -> {
				if (!entity.isAlive() || !entity.getInventory().add(itemStack)) {
					entity.level().addFreshEntity(new ItemEntity(entity.level(), entity.getX(), entity.getY(), entity.getZ(), itemStack));
				}
				if (src != null) {
					src.sendSuccess(() -> formats.skullGiven.format(entity.getGameProfile().name(), profile.name()), true);
				}
			});
		}
	}
}
