package io.github.cavenightingale.essentials.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.cavenightingale.essentials.compat.FloodgateSupport;
import io.github.cavenightingale.essentials.rcon.BetterRconPear;
import io.github.cavenightingale.essentials.utils.Config;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundTransferPacket;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

import static io.github.cavenightingale.essentials.utils.ServerTranslation.formats;

public final class ServerCommand {
	private ServerCommand() {}

	private record Address(String host, int port) {}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("server")
				.requires(PermissionPredicates.custom(context -> {
					CommandSourceStack source = context.get(PermissionContext.COMMAND_SOURCE_STACK);
					return source != null && source.getPlayer() != null && targets().values().stream()
							.anyMatch(target -> address(target, false) != null || address(target, true) != null);
				}, false))
				.executes(context -> list(context.getSource()))
				.then(Commands.argument("name", StringArgument.string())
						.suggests(SuggestionProviders.serverOnly((server, context, builder) ->
								context.getSource().entity() instanceof ServerPlayer player
										? SuggestionContext.suggest(names(player).stream().map(StringArgumentType::escapeIfRequired), builder)
										: builder.buildFuture()))
						.executes(context -> connect(context.getSource(), StringArgumentType.getString(context, "name")))));
	}

	private static int list(CommandSourceStack source) throws CommandSyntaxException {
		List<String> names = names(source.getPlayerOrException());
		if (names.isEmpty()) {
			source.sendSuccess(() -> formats.serverNoTargets.format(), false);
			return 1;
		}
		var list = formats.serverTargets.format();
		for (int i = 0; i < names.size(); i++) {
			if (i > 0) {
				list.append(formats.serverTargetSeparator.format());
			}
			String name = names.get(i);
			list.append(Component.literal(name).withStyle(style -> style.withUnderlined(true)
					.withClickEvent(new ClickEvent.RunCommand("/server " + StringArgumentType.escapeIfRequired(name)))));
		}
		source.sendSuccess(() -> list, false);
		return 1;
	}

	private static int connect(CommandSourceStack source, String name) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		boolean bedrock = FloodgateSupport.isBedrock(player.getUUID());
		Address address = address(targets().get(name), bedrock);
		if (address == null) {
			source.sendFailure(formats.serverUnavailable.format(name));
			return 0;
		}
		if (bedrock) {
			if (!FloodgateSupport.transfer(player.getUUID(), address.host(), address.port())) {
				source.sendFailure(formats.serverTransferFailed.format(name));
				return 0;
			}
		} else {
			player.connection.send(new ClientboundTransferPacket(address.host(), address.port(), Map.of()));
		}
		return 1;
	}

	private static Map<String, BetterRconPear> targets() {
		var adjacentServers = Config.config.adjacentServers;
		return adjacentServers == null ? Map.of() : adjacentServers;
	}

	private static List<String> names(ServerPlayer player) {
		boolean bedrock = FloodgateSupport.isBedrock(player.getUUID());
		return targets().entrySet().stream()
				.filter(entry -> !entry.getKey().isBlank() && address(entry.getValue(), bedrock) != null)
				.map(Map.Entry::getKey).sorted(String.CASE_INSENSITIVE_ORDER.thenComparing(String::compareTo)).toList();
	}

	private static @Nullable Address address(@Nullable BetterRconPear target, boolean bedrock) {
		if (target == null) {
			return null;
		}
		String host = bedrock ? target.bedrockTransferHost() : target.transferHost();
		int configuredPort = bedrock ? target.bedrockTransferPort() : target.transferPort();
		if (configuredPort <= 0 || configuredPort > 65535) {
			return null;
		}
		if (host == null || host.isBlank() || host.length() > 255
				|| host.codePoints().anyMatch(character -> Character.isWhitespace(character) || Character.isISOControl(character))) {
			return null;
		}
		return new Address(host, configuredPort);
	}
}
