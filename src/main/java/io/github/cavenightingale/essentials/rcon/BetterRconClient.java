package io.github.cavenightingale.essentials.rcon;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.cavenightingale.essentials.Essentials;
import io.github.cavenightingale.essentials.inventory.ServerInventories;
import io.github.cavenightingale.essentials.mixin.version.ParseBoxResultAccessor;
import net.minecraft.CrashReport;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.ParseBox;
import net.minecraft.commands.ParseContext;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtException;
import net.minecraft.nbt.ReportedNbtException;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.MinecraftServer;

import static io.github.cavenightingale.essentials.rcon.BetterRconProtocol.*;

/**
 * Handles a single better RCON connection.
 * <p>
 * The connection owns its own {@link BetterRconCommandSource} instances, so the output of
 * different connections can never leak into each other. Incoming packets are read on the
 * reader thread, commands are dispatched to the server thread and every piece of output is
 * encoded into its own RCON packet and queued for the writer thread, which flushes the
 * socket as soon as possible.
 */
public class BetterRconClient implements Runnable {
	private final MinecraftServer server;
	private final String password;
	private final boolean broadcastToAdmins;
	private final String name;
	private final Socket socket;
	private final DataInputStream in;
	private final OutputStream out;
	private final BlockingQueue<byte[]> outQueue = new LinkedBlockingQueue<>();

	private volatile boolean authed;
	private volatile boolean running = true;
	private volatile boolean inventoryConnection;
	private Thread writer;

	public BetterRconClient(MinecraftServer server, String password, Socket socket, boolean broadcastToAdmins) throws IOException {
		this.server = server;
		this.password = password;
		this.broadcastToAdmins = broadcastToAdmins;
		this.name = "BetterRCON Client " + socket.getInetAddress();
		this.socket = socket;
		this.in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
		this.out = new BufferedOutputStream(socket.getOutputStream());
		socket.setSoTimeout(0);
		socket.setTcpNoDelay(true);
	}

	public void start() {
		this.writer = new Thread(this::writerLoop, this.name + " Writer");
		this.writer.setDaemon(true);
		this.writer.start();
		Thread reader = new Thread(this, this.name);
		reader.setDaemon(true);
		reader.start();
	}

	public boolean isRunning() {
		return this.running;
	}

	public boolean shouldBroadcastToAdmins() {
		return this.broadcastToAdmins;
	}

	@Override
	public void run() {
		try {
			while (this.running) {
				BetterRconProtocol.Packet packet = BetterRconProtocol.read(this.in);
				if (packet.type() == SERVERDATA_INVENTORY_REQUEST) {
					this.handleInventory(packet);
				} else if (this.inventoryConnection) {
					CompoundTag response = new CompoundTag();
					response.putString("status", "rejected");
					response.putString("message", "This connection only accepts inventory requests");
					this.sendInventory(packet.id(), response);
				} else if (packet.type() == SERVERDATA_INVENTORY_AUTH) {
					this.authenticateInventory(packet);
				} else if (packet.type() == SERVERDATA_CHAT) {
					this.handleChat(packet);
				} else {
					this.handle(packet.id(), packet.type(), packet.text());
				}
			}
		} catch (IOException ignored) {
			// connection closed or malformed packet, simply stop
		} catch (Exception e) {
			Essentials.LOGGER.error("[BetterRCON] Unexpected error in {}", this.name, e);
		} finally {
			this.stop();
		}
	}

	private void handleChat(Packet packet) {
		if (!this.authed) {
			return;
		}
		this.server.execute(() -> {
			Component message;
			try {
				String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(packet.body())).toString();
				message = ComponentSerialization.CODEC.parse(this.server.registryAccess().createSerializationContext(JsonOps.INSTANCE),
						JsonParser.parseString(json)).getOrThrow();
			} catch (RuntimeException | CharacterCodingException exception) {
				CrashReport report = CrashReport.forThrowable(exception, "Parsing cross-server chat message");
				var category = report.addCategory("BetterRCON chat packet");
				category.setDetail("Connection", this.name);
				category.setDetail("Request ID", packet.id());
				category.setDetail("Payload size in bytes", packet.body().length);
				BetterRconPeers peers = BetterRcon.peers();
				if (peers != null) {
					peers.recordChatCrash(report);
				}
				return;
			}
			this.server.getPlayerList().broadcastSystemMessage(message, false);
		});
	}

	private void handle(int id, int type, String body) {
		switch (type) {
			case SERVERDATA_AUTH -> {
				if (!body.isEmpty() && body.equals(this.password)) {
					this.authed = true;
					this.enqueue(encode(id, SERVERDATA_AUTH_RESPONSE, ""));
				} else {
					this.authed = false;
					this.enqueue(encode(AUTH_FAILURE_ID, SERVERDATA_AUTH_RESPONSE, ""));
				}
			}
			case SERVERDATA_EXECCOMMAND -> {
				if (this.authed) {
					this.execute(body, id);
				} else {
					this.enqueue(encode(AUTH_FAILURE_ID, SERVERDATA_AUTH_RESPONSE, ""));
				}
			}
			default -> this.enqueue(encode(id, SERVERDATA_RESPONSE_VALUE, "Unknown request " + Integer.toHexString(type)));
		}
	}

	private synchronized void authenticateInventory(Packet packet) throws IOException {
		ServerInventories inventories = ServerInventories.get(this.server);
		if (!this.running || this.authed || packet.text().isEmpty() || !packet.text().equals(this.password)
				|| inventories == null || !inventories.acceptRemote(this)) {
			this.enqueue(encode(AUTH_FAILURE_ID, SERVERDATA_AUTH_RESPONSE, ""));
			return;
		}
		this.inventoryConnection = true;
		this.socket.setSoTimeout(30_000);
		this.socket.setKeepAlive(true);
		this.authed = true;
		this.enqueue(encode(packet.id(), SERVERDATA_AUTH_RESPONSE, ""));
	}

	private void handleInventory(Packet packet) throws IOException {
		if (!this.authed || !this.inventoryConnection) {
			this.enqueue(encode(AUTH_FAILURE_ID, SERVERDATA_AUTH_RESPONSE, ""));
			return;
		}
		ServerInventories inventories = ServerInventories.get(this.server);
		if (inventories == null) {
			CompoundTag response = new CompoundTag();
			response.putString("status", "rejected");
			response.putString("message", "The remote server is shutting down");
			this.sendInventory(packet.id(), response);
			return;
		}
		CompoundTag request;
		try {
			request = InventoryRconConnection.decodeInventory(packet.body());
		} catch (IOException | NbtException | ReportedNbtException e) {
			request = new CompoundTag();
		}
		inventories.receiveRemote(this, packet.id(), request);
	}

	public void sendInventory(int id, CompoundTag response) {
		try {
			this.sendInventory(inventoryPacket(id, response));
		} catch (IOException e) {
			Essentials.LOGGER.warn("[BetterRCON] Cannot encode inventory response", e);
		}
	}

	public static byte[] inventoryPacket(int id, CompoundTag response) throws IOException {
		return InventoryRconConnection.encodeInventory(id, SERVERDATA_INVENTORY_RESPONSE, response);
	}

	public void sendInventory(byte[] packet) {
		if (this.running && this.authed) {
			this.enqueue(packet);
		}
	}

	private void execute(String command, int requestId) {
		// Run on the server thread, but do not block the connection while the command runs.
		this.server.execute(() -> {
			BetterRconCommandSource source = new BetterRconCommandSource(this.server, this, requestId);
			try {
				String input = Commands.trimOptionalPrefix(command);
				CommandSourceStack stack = source.createCommandSourceStack();
				ParseBox.Result result = this.server.getCommands().parseBox().parse(input, ParseContext.of(stack));
				BetterRconReturnModifier.prepareParseFailure(
						((ParseBoxResultAccessor) result).serveressentials_getParseResults(), source);
				Commands.performCommand(stack, result, input);
			} catch (Throwable t) {
				source.sendSystemMessage(Component.literal("Error executing: " + command + " (" + t.getMessage() + ")"));
			} finally {
				source.sendReturnValue(false, 0);
			}
		});
	}

	/**
	 * Encodes and enqueues a single response packet. Called once per
	 * {@code sendSystemMessage}, which is what keeps one message mapped to exactly one packet.
	 */
	public void sendResponse(int requestId, String text) {
		if (!this.running) {
			return;
		}
		this.enqueue(encode(requestId, SERVERDATA_RESPONSE_VALUE, text));
	}

	public void sendJsonComponent(int requestId, Component component) {
		if (!this.running) {
			return;
		}
		ComponentSerialization.CODEC.encodeStart(this.server.registryAccess().createSerializationContext(JsonOps.INSTANCE), component)
				.ifSuccess(json -> this.enqueue(encode(requestId, SERVERDATA_JSON_COMPONENT, json.toString())))
				.ifError(error -> Essentials.LOGGER.warn("[BetterRCON] Cannot encode command output: {}", error.message()));
	}

	/** Sends a successful command result using the original request ID. */
	public void sendReturnValue(int requestId, int value) {
		this.sendReturnValue(requestId, true, value);
	}

	/** Sends a signed 32-bit little-endian result followed by a one-byte success flag. */
	public void sendReturnValue(int requestId, boolean success, int value) {
		if (!this.running) {
			return;
		}
		byte[] body = ByteBuffer.allocate(RETURN_VALUE_SIZE).order(ByteOrder.LITTLE_ENDIAN)
				.putInt(value).put((byte) (success ? 1 : 0)).array();
		this.enqueue(encode(requestId, SERVERDATA_RETURN_VALUE, body));
	}

	private void enqueue(byte[] packet) {
		this.outQueue.add(packet);
	}

	private void writerLoop() {
		try {
			while (this.running || !this.outQueue.isEmpty()) {
				byte[] packet = this.outQueue.poll(250, TimeUnit.MILLISECONDS);
				if (packet == null) {
					continue;
				}
				this.out.write(packet);
				this.out.flush();
			}
		} catch (InterruptedException ignored) {
			// shutting down
		} catch (IOException ignored) {
			// client gone
			this.stop();
		}
	}

	public synchronized void stop() {
		if (!this.running) {
			return;
		}
		this.running = false;
		if (this.inventoryConnection) {
			ServerInventories inventories = ServerInventories.get(this.server);
			if (inventories != null) {
				inventories.disconnectRemote(this);
			}
		}
		if (this.writer != null) {
			this.writer.interrupt();
		}
		try {
			this.socket.close();
		} catch (IOException ignored) {
		}
	}
}
