package io.github.cavenightingale.essentials.compat;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagNetworkSerialization.NetworkPayload;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;

public final class MinecraftCompat {
	public static final String ENDERMAN_CLASS = "net.minecraft.world.entity.monster.EnderMan";

	public static EntityType<ArmorStand> armorStandType() {
		return EntityTypes.ARMOR_STAND;
	}

	public static void makeInvulnerable(Entity entity) {
		entity.setInvulnerable(true);
	}

	public static void drop(ServerPlayer player, ItemStack stack) {
		player.drop(stack, false);
	}

	public static NetworkPayload readTagPayload(FriendlyByteBuf buffer) {
		return NetworkPayload.read(buffer);
	}
}
