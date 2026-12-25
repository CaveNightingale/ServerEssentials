package io.github.cavenightingale.essentials.commands;

import net.minecraft.commands.arguments.DoubleArgument;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import io.github.cavenightingale.essentials.misc.SeatEntity;
import static io.github.cavenightingale.essentials.utils.CommandPredicates.opLevel;
import io.github.cavenightingale.essentials.utils.Config;
import io.github.cavenightingale.essentials.utils.PlayerData;
import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.item.ItemStack;

public class MiscCommand {

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("afk").requires(opLevel(0)).executes(s -> execAfk(s.getSource().getPlayerOrException())));
		dispatcher.register(Commands.literal("hat").requires(opLevel(0)).executes(s -> execHat(s.getSource().getPlayerOrException())));
		dispatcher.register(Commands.literal("ping").requires(opLevel(0)).executes(s -> execPing(s.getSource())));
		dispatcher.register(Commands.literal("fly").requires(opLevel(1)).executes(s -> execFly(s.getSource())));
		dispatcher.register(Commands.literal("sit").requires(PermissionPredicates.custom(context -> Config.config.sitEnabled, false))
				.executes(s -> execSit(s.getSource(), 0.0))
				.then(Commands.argument("offset", DoubleArgument.doubleArg()).requires(opLevel(2)).executes(s -> execSit(s.getSource(), DoubleArgumentType.getDouble(s, "offset")))));
	}

	private static int execAfk(ServerPlayer src) {
		PlayerData data = PlayerData.get(src);
		data.setServerEssentials_afk(!data.isServerEssentials_afk());
		return 0;
	}

	private static int execHat(ServerPlayer player) {
		ItemStack hand = player.getMainHandItem(), head = player.getItemBySlot(EquipmentSlot.HEAD);
		player.getInventory().setItem(player.getInventory().getSelectedSlot(), head);
		player.setItemSlot(EquipmentSlot.HEAD, hand);
		return 1;
	}

	private static int execPing(CommandSourceStack src) throws CommandSyntaxException {
		int ping = src.getPlayerOrException().connection.latency();
		src.sendSuccess(() -> Component.literal("Ping: " + ping + "ms"), false);
		return ping;
	}

	private static int execFly(CommandSourceStack src) throws CommandSyntaxException {
		ServerPlayer player = src.getPlayerOrException();
		if(player.gameMode.getGameModeForPlayer().isSurvival()) {
			Abilities abilities = player.getAbilities();
			abilities.mayfly = !abilities.mayfly;
			player.onUpdateAbilities();
			src.sendSuccess(() -> (abilities.mayfly ? formats.miscFlyEnabled : formats.miscFlyDisabled).format(), true);
			return abilities.mayfly ? 1 : 2;
		} else {
			src.sendFailure(formats.miscFlyUnsupported.format());
			return 0;
		}
	}

	private static int execSit(CommandSourceStack src, double offset) throws CommandSyntaxException {
		if(!Config.config.sitEnabled || !SeatEntity.sit(src.getPlayerOrException(), BlockPos.containing(src.getPosition()), offset)) {
			src.sendFailure(formats.miscSitFailed.format());
			return 0;
		}
		return 1;
	}
}
