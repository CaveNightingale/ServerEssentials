package io.github.cavenightingale.essentials.commands;

import java.util.LinkedList;
import java.util.UUID;

import com.mojang.brigadier.CommandDispatcher;

import static io.github.cavenightingale.essentials.utils.CommandPredicates.opLevel;
import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public class TpaCommand {
	private record TpaRequest(UUID from, UUID to, long time, boolean reverse) {
		public void accept(MinecraftServer server) {
			ServerPlayer from1 = server.getPlayerList().getPlayer(from);
			ServerPlayer to1 = server.getPlayerList().getPlayer(to);
			if(from1 != null && to1 != null) {
				if(reverse) {
					ServerPlayer tmp = from1;
					from1 = to1;
					to1 = tmp;
				}
				if(from1.level() instanceof ServerLevel dest) {
					from1.teleportTo(dest, to1.getX(), to1.getY(), to1.getZ(), java.util.Set.of(), to1.getYRot(), to1.getXRot(), true);
				}
				from1.sendSystemMessage(formats.tpaAccepted.format().withStyle(ChatFormatting.GREEN), false);
				to1.sendSystemMessage(formats.tpaAccepted.format().withStyle(ChatFormatting.GREEN), false);
			}
			requests.remove(this);
		}

		public void deny(MinecraftServer server) {
			ServerPlayer from1 = server.getPlayerList().getPlayer(from);
			ServerPlayer to1 = server.getPlayerList().getPlayer(to);
			if(from1 != null && to1 != null) {
				from1.sendSystemMessage(formats.tpaDenied.format().withStyle(ChatFormatting.RED), false);
				to1.sendSystemMessage(formats.tpaDenied.format().withStyle(ChatFormatting.RED), false);
			}
			requests.remove(this);
		}

		public void cancel(MinecraftServer server) {
			ServerPlayer from1 = server.getPlayerList().getPlayer(from);
			ServerPlayer to1 = server.getPlayerList().getPlayer(to);
			if(from1 != null && to1 != null) {
				from1.sendSystemMessage(formats.tpaCancelled.format().withStyle(ChatFormatting.BLUE), false);
				to1.sendSystemMessage(formats.tpaCancelled.format().withStyle(ChatFormatting.BLUE), false);
			}
			requests.remove(this);
		}
	}
	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("tpa").requires(opLevel(0)).then(Commands.argument("target", EntityArgument.player()).executes(
				ctx -> requestTeleport(ctx.getSource().getPlayerOrException(), EntityArgument.getPlayer(ctx, "target"), false))));
		dispatcher.register(Commands.literal("tpahere").requires(opLevel(0)).then(Commands.argument("target", EntityArgument.player()).executes(
				ctx -> requestTeleport(ctx.getSource().getPlayerOrException(), EntityArgument.getPlayer(ctx, "target"), true))));
		dispatcher.register(Commands.literal("tpaccept").requires(opLevel(0)).executes(ctx -> {
			requests.stream().filter(s -> s.to.equals(ctx.getSource().getEntity().getUUID())).toList().forEach(req -> req.accept(ctx.getSource().getServer()));
			return 0;
		}));
		dispatcher.register(Commands.literal("tpdeny").requires(opLevel(0)).executes(ctx -> {
			requests.stream().filter(s -> s.to.equals(ctx.getSource().getEntity().getUUID())).toList().forEach(req -> req.deny(ctx.getSource().getServer()));
			return 0;
		}));
		dispatcher.register(Commands.literal("tpcancel").requires(opLevel(0)).executes(ctx -> {
			requests.stream().filter(s -> s.from.equals(ctx.getSource().getEntity().getUUID())).toList().forEach(req -> req.cancel(ctx.getSource().getServer()));
			return 0;
		}));
	}

	private static final LinkedList<TpaRequest> requests = new LinkedList<>();

	public static void tick(MinecraftServer server) {
		while(!requests.isEmpty() && requests.peek().time < System.currentTimeMillis() - 1000 * 120) {
			requests.peek().deny(server);
		}
	}

	public static int requestTeleport(ServerPlayer from, ServerPlayer to, boolean reserve) {
		from.sendSystemMessage((reserve ? formats.tpaFromMsgReverse :  formats.tpaFromMsg).format(to.getGameProfile().name()).withStyle(ChatFormatting.GREEN, ChatFormatting.ITALIC), false);
		to.sendSystemMessage((reserve ? formats.tpaToMsgReverse : formats.tpaToMsg).format(from.getGameProfile().name()).withStyle(ChatFormatting.GREEN, ChatFormatting.ITALIC), false);
		to.sendSystemMessage(formats.tpaSuggestAccept.format().withStyle(ChatFormatting.DARK_GREEN, ChatFormatting.ITALIC).withStyle(style -> style.withClickEvent(new ClickEvent.RunCommand("/tpaccept"))), false);
		to.sendSystemMessage(formats.tpaSuggestDeny.format().withStyle(ChatFormatting.DARK_GREEN, ChatFormatting.ITALIC).withStyle(style -> style.withClickEvent(new ClickEvent.RunCommand("/tpdeny"))), false);
		requests.add(new TpaRequest(from.getUUID(), to.getUUID(), System.currentTimeMillis(), reserve));
		return 1;
	}
}
