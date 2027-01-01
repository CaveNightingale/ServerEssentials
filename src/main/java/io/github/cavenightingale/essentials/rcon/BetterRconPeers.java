package io.github.cavenightingale.essentials.rcon;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.cavenightingale.essentials.Essentials;
import net.minecraft.CrashReport;
import net.minecraft.ReportedException;
import net.minecraft.commands.CommandResultCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.MinecraftServer;

import static io.github.cavenightingale.essentials.rcon.BetterRconProtocol.*;

public final class BetterRconPeers {
	private static final int CONNECT_TIMEOUT_MS = 5_000;
	private static final int COMPLETED_OUTPUT_ROUTES = 256;

	private final MinecraftServer server;
	private final Map<Endpoint, Connection> connections = new HashMap<>();
	private final AtomicReference<CrashReport> chatCrash = new AtomicReference<>();
	private boolean stopped;

	private record Endpoint(String host, int port, String password) {}

	private sealed interface Outbound permits Request, Chat {}

	private record Request(String command, Consumer<Component> output, CommandResultCallback result) implements Outbound {}

	private record Chat(byte[] packet) implements Outbound {}

	BetterRconPeers(MinecraftServer server) {
		this.server = server;
	}

	public void execute(String name, BetterRconPear peer, String command,
			Consumer<Component> output, CommandResultCallback result) {
		this.submit(name, peer, new Request(command, output, result));
	}

	public void sendChat(String name, BetterRconPear peer, byte[] body) {
		try {
			this.submit(name, peer, new Chat(encode(0, SERVERDATA_CHAT, body)));
		} catch (ArithmeticException exception) {
			CrashReport report = CrashReport.forThrowable(exception, "Encoding cross-server chat packet");
			var category = report.addCategory("BetterRCON chat packet");
			category.setDetail("Peer", name);
			category.setDetail("Payload size in bytes", body.length);
			this.recordChatCrash(report);
		}
	}

	public void recordChatCrash(CrashReport report) {
		this.chatCrash.compareAndSet(null, report);
	}

	public void throwPendingChatCrash() {
		CrashReport report = this.chatCrash.getAndSet(null);
		if (report != null) {
			throw new ReportedException(report);
		}
	}

	private synchronized void submit(String name, BetterRconPear peer, Outbound request) {
		if (this.stopped) {
			return;
		}
		Endpoint endpoint = new Endpoint(peer.host(), peer.port(), peer.password());
		Connection connection = this.connections.get(endpoint);
		if (connection == null) {
			connection = new Connection(name, endpoint);
			this.connections.put(endpoint, connection);
			connection.requests.add(request);
			connection.writer.start();
		} else {
			connection.requests.add(request);
		}
	}

	void stop() {
		List<Connection> active;
		synchronized (this) {
			this.stopped = true;
			active = List.copyOf(this.connections.values());
			this.connections.clear();
		}
		active.forEach(connection -> connection.close(null));
	}

	private final class Connection {
		private final String name;
		private final Endpoint endpoint;
		private final Socket socket = new Socket();
		private final BlockingQueue<Outbound> requests = new LinkedBlockingQueue<>();
		private final Map<Integer, Request> pending = new ConcurrentHashMap<>();
		private final Thread writer;
		private boolean closed;

		Connection(String name, Endpoint endpoint) {
			this.name = name;
			this.endpoint = endpoint;
			this.writer = Thread.ofVirtual().name("BetterRCON peer writer " + name).unstarted(this::write);
		}

		private void write() {
			try {
				if (this.endpoint.host() == null || this.endpoint.host().isBlank()
						|| this.endpoint.port() < 1 || this.endpoint.port() > 65535
						|| this.endpoint.password() == null || this.endpoint.password().isEmpty()) {
					throw new IOException("Invalid peer address or empty password");
				}
				this.socket.connect(new InetSocketAddress(this.endpoint.host(), this.endpoint.port()), CONNECT_TIMEOUT_MS);
				this.socket.setTcpNoDelay(true);
				this.socket.setSoTimeout(CONNECT_TIMEOUT_MS);
				DataInputStream input = new DataInputStream(new BufferedInputStream(this.socket.getInputStream()));
				OutputStream output = new BufferedOutputStream(this.socket.getOutputStream());
				writePacket(output, encode(0, SERVERDATA_AUTH, this.endpoint.password()));
				Packet reply = BetterRconProtocol.read(input);
				if (reply.id() != 0 || reply.type() != SERVERDATA_AUTH_RESPONSE) {
					throw new IOException("Authentication failed");
				}
				this.socket.setSoTimeout(0);
				Thread.ofVirtual().name("BetterRCON peer reader " + this.name).start(() -> this.read(input));

				int nextId = 1;
				while (!Thread.currentThread().isInterrupted()) {
					Outbound outgoing = this.requests.take();
					if (outgoing instanceof Chat chat) {
						writePacket(output, chat.packet());
						continue;
					}
					Request request = (Request) outgoing;
					int id = nextId;
					nextId = nextId == Integer.MAX_VALUE ? 1 : nextId + 1;
					byte[] packet = encode(id, SERVERDATA_EXECCOMMAND, request.command());
					if (this.pending.putIfAbsent(id, request) != null) {
						throw new IOException("Too many pending requests");
					}
					writePacket(output, packet);
				}
			} catch (InterruptedException ignored) {
				this.close(null);
			} catch (IOException | RuntimeException e) {
				this.close(e);
			} finally {
				this.close(null);
			}
		}

		private void read(DataInputStream input) {
			// BetterRCON sources can emit more output after their command result arrives.
			LinkedHashMap<Integer, Consumer<Component>> completedOutput = new LinkedHashMap<>();
			try {
				while (true) {
					Packet packet = BetterRconProtocol.read(input);
					if (packet.id() == AUTH_FAILURE_ID && packet.type() == SERVERDATA_AUTH_RESPONSE) {
						throw new IOException("Peer rejected the command request");
					}
					Request request = this.pending.get(packet.id());
					switch (packet.type()) {
						case SERVERDATA_JSON_COMPONENT, SERVERDATA_RESPONSE_VALUE -> {
							Consumer<Component> output = request != null ? request.output() : completedOutput.get(packet.id());
							if (output != null) {
								server.execute(() -> this.forwardOutput(packet, output));
							}
						}
						case SERVERDATA_RETURN_VALUE -> {
							if (request == null || packet.body().length != RETURN_VALUE_SIZE) {
								continue;
							}
							ByteBuffer body = ByteBuffer.wrap(packet.body()).order(ByteOrder.LITTLE_ENDIAN);
							int value = body.getInt();
							byte success = body.get();
							if (success != 0 && success != 1) {
								throw new IOException("Invalid command success flag");
							}
							this.pending.remove(packet.id());
							completedOutput.put(packet.id(), request.output());
							if (completedOutput.size() > COMPLETED_OUTPUT_ROUTES) {
								completedOutput.pollFirstEntry();
							}
							server.execute(() -> request.result().onResult(success == 1, value));
						}
						default -> {
						}
					}
				}
			} catch (IOException | RuntimeException e) {
				this.close(e);
			}
		}

		private void forwardOutput(Packet packet, Consumer<Component> output) {
			if (packet.type() == SERVERDATA_RESPONSE_VALUE) {
				output.accept(Component.literal(packet.text()));
				return;
			}
			try {
				ComponentSerialization.CODEC.parse(server.registryAccess().createSerializationContext(JsonOps.INSTANCE),
								JsonParser.parseString(packet.text()))
						.ifSuccess(output)
						.ifError(error -> Essentials.LOGGER.warn("[BetterRCON] Cannot decode output from peer {}: {}", this.name, error.message()));
			} catch (RuntimeException e) {
				Essentials.LOGGER.warn("[BetterRCON] Cannot forward output from peer {}", this.name, e);
			}
		}

		private void close(Exception failure) {
			synchronized (BetterRconPeers.this) {
				if (this.closed) {
					return;
				}
				this.closed = true;
				connections.remove(this.endpoint, this);
				if (failure != null && !stopped) {
					Essentials.LOGGER.warn("[BetterRCON] Peer {} ({}:{}) disconnected or could not connect: {}",
							this.name, this.endpoint.host(), this.endpoint.port(), failure.toString());
				}
			}
			try {
				this.socket.close();
			} catch (IOException ignored) {
			}
			this.writer.interrupt();
		}
	}

	private static void writePacket(OutputStream output, byte[] packet) throws IOException {
		output.write(packet);
		output.flush();
	}
}
