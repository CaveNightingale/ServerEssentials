package io.github.cavenightingale.essentials.rcon;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

import static io.github.cavenightingale.essentials.rcon.BetterRconProtocol.*;

public final class InventoryRconConnection {
	private static final int TIMEOUT_MS = 5_000;

	private final Consumer<Runnable> dispatch;
	private final BetterRconPear peer;
	private final BiConsumer<Integer, CompoundTag> responses;
	private final Consumer<String> disconnected;
	private final Socket socket = new Socket();
	private final BlockingQueue<byte[]> outgoing = new LinkedBlockingQueue<>();
	private final Thread reader;
	private final Thread writer;
	private volatile boolean closed;
	private volatile boolean authenticated;

	public InventoryRconConnection(Consumer<Runnable> dispatch, BetterRconPear peer, BiConsumer<Integer, CompoundTag> responses,
			Consumer<String> disconnected) {
		this.dispatch = dispatch;
		this.peer = peer;
		this.responses = responses;
		this.disconnected = disconnected;
		this.reader = Thread.ofVirtual().name("BetterRCON inventory reader").unstarted(this::read);
		this.writer = Thread.ofVirtual().name("BetterRCON inventory writer").unstarted(this::write);
	}

	public void start(int requestId, CompoundTag request) throws IOException {
		this.send(requestId, request);
		this.reader.start();
	}

	public void send(int requestId, CompoundTag request) throws IOException {
		if (this.closed) {
			throw new IOException("Inventory connection is closed");
		}
		this.outgoing.add(encodeInventory(requestId, SERVERDATA_INVENTORY_REQUEST, request));
	}

	public boolean authenticated() {
		return this.authenticated;
	}

	private void read() {
		try {
			if (this.peer.host() == null || this.peer.host().isBlank() || this.peer.port() < 1
					|| this.peer.port() > 65535 || this.peer.password() == null || this.peer.password().isEmpty()) {
				this.fail("Invalid peer address or empty password");
				return;
			}
			this.socket.connect(new InetSocketAddress(this.peer.host(), this.peer.port()), TIMEOUT_MS);
			this.socket.setTcpNoDelay(true);
			this.socket.setKeepAlive(true);
			this.socket.setSoTimeout(TIMEOUT_MS);
			DataInputStream input = new DataInputStream(new BufferedInputStream(this.socket.getInputStream()));
			OutputStream output = this.socket.getOutputStream();
			output.write(encode(0, SERVERDATA_INVENTORY_AUTH, this.peer.password()));
			Packet auth = BetterRconProtocol.read(input);
			if (auth.id() != 0 || auth.type() != SERVERDATA_AUTH_RESPONSE) {
				this.fail("BetterRCON authentication failed");
				return;
			}
			this.socket.setSoTimeout(0);
			this.authenticated = true;
			this.writer.start();
			while (!this.closed) {
				Packet packet = BetterRconProtocol.read(input);
				if (packet.type() != SERVERDATA_INVENTORY_RESPONSE) {
					this.fail("Peer does not support the inventory protocol");
					return;
				}
				CompoundTag response = decodeInventory(packet.body());
				this.dispatch.accept(() -> this.responses.accept(packet.id(), response));
			}
		} catch (IOException | RuntimeException e) {
			this.fail(e.toString());
		}
	}

	private void write() {
		try {
			OutputStream output = new BufferedOutputStream(this.socket.getOutputStream());
			while (!this.closed) {
				output.write(this.outgoing.take());
				output.flush();
			}
		} catch (InterruptedException ignored) {
			// Closing the connection also stops the writer.
		} catch (IOException | RuntimeException e) {
			this.fail(e.toString());
		}
	}

	private synchronized void fail(String reason) {
		if (!this.closed) {
			this.close();
			this.dispatch.accept(() -> this.disconnected.accept(reason));
		}
	}

	public synchronized void close() {
		this.closed = true;
		try {
			this.socket.close();
		} catch (IOException ignored) {
		}
		this.reader.interrupt();
		this.writer.interrupt();
	}

	public static byte[] encodeInventory(int id, int type, CompoundTag tag) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		NbtIo.writeUnnamedTag(tag, new DataOutputStream(bytes));
		if (bytes.size() > MAX_PACKET_SIZE - 10) {
			throw new IOException("Inventory packet exceeds the BetterRCON size limit");
		}
		return encode(id, type, bytes.toByteArray());
	}

	public static CompoundTag decodeInventory(byte[] bytes) throws IOException {
		DataInputStream input = new DataInputStream(new ByteArrayInputStream(bytes));
		CompoundTag tag = NbtIo.read(input, NbtAccounter.create(MAX_PACKET_SIZE * 4L));
		if (input.available() != 0) {
			throw new IOException("Unexpected trailing inventory packet data");
		}
		return tag;
	}
}
