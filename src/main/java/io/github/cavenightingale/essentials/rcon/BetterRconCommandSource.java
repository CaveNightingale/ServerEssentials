package io.github.cavenightingale.essentials.rcon;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.rcon.RconConsoleSource;

/**
 * The command source used by the better RCON implementation.
 * <p>
 * It extends the vanilla {@link RconConsoleSource} (called {@code RconCommandSource} on
 * older mappings) on purpose: other mods and commands that inspect the executor of a
 * command will still recognise it as a vanilla RCON source, both through
 * {@code instanceof RconConsoleSource} and through the {@code "Rcon"} name of the
 * {@link net.minecraft.commands.CommandSourceStack} created by the super class.
 * <p>
 * The important difference to vanilla is that the output is <b>not</b> buffered until the
 * command returns. Every {@link #sendSystemMessage(Component)} is forwarded to the owning
 * connection immediately, so it can be sent as its own RCON packet right away. Messages
 * produced after the command returned (asynchronous commands) are therefore still delivered
 * to the client, instead of piling up for the next command.
 */
public class BetterRconCommandSource extends RconConsoleSource {
	private final BetterRconClient client;
	private final int requestId;

	public BetterRconCommandSource(MinecraftServer server, BetterRconClient client, int requestId) {
		super(server);
		this.client = client;
		this.requestId = requestId;
	}

	@Override
	public void sendSystemMessage(Component message) {
		// sendResponse merely enqueues into a thread-safe BlockingQueue, no locking needed here.
		this.client.sendResponse(this.requestId, message.getString());
	}

	@Override
	public boolean shouldInformAdmins() {
		return this.client.shouldBroadcastToAdmins();
	}
}
