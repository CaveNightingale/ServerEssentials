package io.github.cavenightingale.essentials.chat;

import com.mojang.serialization.JsonOps;
import io.github.cavenightingale.essentials.Essentials;
import io.github.cavenightingale.essentials.rcon.BetterRcon;
import io.github.cavenightingale.essentials.text.TextCompiler;
import io.github.cavenightingale.essentials.text.TextFunction;
import io.github.cavenightingale.essentials.text.TextLibrary;
import io.github.cavenightingale.essentials.text.TextLike;
import io.github.cavenightingale.essentials.text.TextRuntime;
import io.github.cavenightingale.essentials.utils.Config;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

public final class CrossServerChat {
	private static final Path PREFIX_FILE = Path.of("config/Essentials/manpages/_server_chat_prefix.txt");
	private static @Nullable TextFunction prefix;

	private record PeerAddress(String host, int port) {}

	private CrossServerChat() {}

	public static void register() {
		reload();
		ServerMessageEvents.CHAT_MESSAGE.register(CrossServerChat::relay);
	}

	public static void reload() {
		prefix = null;
		try {
			prefix = TextCompiler.compile(Files.readString(PREFIX_FILE));
		} catch (NoSuchFileException ignored) {
			// Use the default prefix when the file is absent.
		} catch (IOException | TextCompiler.TextSyntaxException exception) {
			Essentials.LOGGER.warn("Could not load the cross-server chat prefix {}", PREFIX_FILE, exception);
		}
	}

	private static void relay(PlayerChatMessage message, ServerPlayer player, ChatType.Bound chatType) {
		var connections = BetterRcon.peers();
		var peers = Config.config.adjacentServers;
		if (!chatType.chatType().is(ChatType.CHAT) || connections == null || peers == null
				|| peers.values().stream().noneMatch(peer -> peer != null && peer.chat())) {
			return;
		}
		String filtered = message.filterMask().apply(message.signedContent());
		if (filtered == null) {
			return;
		}
		Component text = Component.empty().append(renderPrefix(player)).append(chatType.decorate(Component.literal(filtered)));
		ComponentSerialization.CODEC.encodeStart(player.level().registryAccess().createSerializationContext(JsonOps.INSTANCE), text)
				.ifSuccess(json -> {
					byte[] body = json.toString().getBytes(StandardCharsets.UTF_8);
					Set<PeerAddress> sent = new HashSet<>();
					peers.forEach((name, peer) -> {
						if (peer != null && peer.chat() && sent.add(new PeerAddress(peer.host(), peer.port()))) {
							connections.sendChat(name, peer, body);
						}
					});
				})
				.ifError(error -> Essentials.LOGGER.warn("Could not encode cross-server chat: {}", error.message()));
	}

	private static Component renderPrefix(ServerPlayer player) {
		if (prefix != null) {
			TextRuntime runtime = new TextRuntime().applyModifier(TextLibrary::openStyles, TextLibrary::openLinks);
			runtime.putVar("player", TextLike.string(player.getGameProfile().name()));
			try {
				return runtime.invoke(prefix).toText();
			} catch (TextRuntime.TextRuntimeException | IllegalArgumentException exception) {
				Essentials.LOGGER.warn("Could not render the cross-server chat prefix {}", PREFIX_FILE, exception);
			}
		}
		return Component.empty();
	}
}
