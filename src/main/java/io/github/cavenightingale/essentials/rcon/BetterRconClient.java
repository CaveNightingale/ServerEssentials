package io.github.cavenightingale.essentials.rcon;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import io.github.cavenightingale.essentials.Essentials;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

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
	// RCON packet types (identical to the vanilla protocol)
	private static final int SERVERDATA_RESPONSE_VALUE = 0;
	private static final int SERVERDATA_EXECCOMMAND = 2;
	private static final int SERVERDATA_AUTH_RESPONSE = 2;
	private static final int SERVERDATA_AUTH = 3;
	private static final int SERVERDATA_AUTH_FAILURE = -1;

	/** Upper bound for a single incoming packet, protects against malformed/hostile input. */
	private static final int MAX_PACKET_SIZE = 1 << 20;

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
				int length = Integer.reverseBytes(this.in.readInt());
				if (length < 10 || length > MAX_PACKET_SIZE) {
					break;
				}
				byte[] payload = new byte[length];
				this.in.readFully(payload);
				int id = readInt(payload, 0);
				int type = readInt(payload, 4);
				String body = new String(payload, 8, length - 10, StandardCharsets.UTF_8);
				this.handle(id, type, body);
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
					this.enqueue(encode(SERVERDATA_AUTH_FAILURE, SERVERDATA_AUTH_RESPONSE, ""));
				}
			}
			case SERVERDATA_EXECCOMMAND -> {
				if (this.authed) {
					this.execute(body, id);
				} else {
					this.enqueue(encode(SERVERDATA_AUTH_FAILURE, SERVERDATA_AUTH_RESPONSE, ""));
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
				CommandSourceStack stack = source.createCommandSourceStack();
				this.server.getCommands().performPrefixedCommand(stack, command);
			} catch (Throwable t) {
				source.sendSystemMessage(Component.literal("Error executing: " + command + " (" + t.getMessage() + ")"));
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

	private static int readInt(byte[] bytes, int offset) {
		return (bytes[offset + 3] << 24) | ((bytes[offset + 2] & 0xFF) << 16) | ((bytes[offset + 1] & 0xFF) << 8) | (bytes[offset] & 0xFF);
	}

	/** Encodes a packet in the little-endian RCON wire format. */
	private static byte[] encode(int id, int type, String body) {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		ByteBuffer buffer = ByteBuffer.allocate(bytes.length + 14).order(ByteOrder.LITTLE_ENDIAN);
		buffer.putInt(bytes.length + 10);
		buffer.putInt(id);
		buffer.putInt(type);
		buffer.put(bytes);
		buffer.put((byte) 0);
		buffer.put((byte) 0);
		return buffer.array();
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
