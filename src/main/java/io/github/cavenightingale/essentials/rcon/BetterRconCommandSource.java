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
	private volatile boolean jsonResponse;
	private boolean returnResponse;
	private boolean resultSent;

	public BetterRconCommandSource(MinecraftServer server, BetterRconClient client, int requestId) {
		super(server);
		this.client = client;
		this.requestId = requestId;
	}

	@Override
	public void sendSystemMessage(Component message) {
		if (this.jsonResponse) {
			this.client.sendJsonComponent(this.requestId, message);
		} else {
			this.client.sendResponse(this.requestId, message.getString());
		}
	}

	public boolean startReturnResponse(boolean json) {
		if (this.returnResponse) {
			return false;
		}
		this.returnResponse = true;
		this.jsonResponse = json;
		return true;
	}

	public void sendReturnValue(boolean success, int value) {
		if (this.returnResponse && !this.resultSent) {
			this.resultSent = true;
			this.client.sendReturnValue(this.requestId, success, value);
		}
	}

	@Override
	public boolean shouldInformAdmins() {
		return this.client.shouldBroadcastToAdmins();
	}
}
