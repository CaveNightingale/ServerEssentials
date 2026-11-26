package io.github.cavenightingale.essentials.rcon;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import io.github.cavenightingale.essentials.Essentials;
import com.mojang.serialization.JsonOps;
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
				this.handle(packet.id(), packet.type(), packet.text());
			}
		} catch (IOException ignored) {
			// connection closed or malformed packet, simply stop
		} catch (Exception e) {
			Essentials.LOGGER.error("[BetterRCON] Unexpected error in {}", this.name, e);
		} finally {
			this.stop();
		}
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

	private void execute(String command, int requestId) {
		// Run on the server thread, but do not block the connection while the command runs.
		this.server.execute(() -> {
			BetterRconCommandSource source = new BetterRconCommandSource(this.server, this, requestId);
			try {
				this.server.getCommands().performPrefixedCommand(source.createCommandSourceStack(), command);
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
		if (this.writer != null) {
			this.writer.interrupt();
		}
		try {
			this.socket.close();
		} catch (IOException ignored) {
		}
	}
}
