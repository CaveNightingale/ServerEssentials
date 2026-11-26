package io.github.cavenightingale.essentials.rcon;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import io.github.cavenightingale.essentials.Essentials;
import io.github.cavenightingale.essentials.utils.Config;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;

/**
 * A second RCON implementation that is independent from the vanilla one and can be
 * configured through the {@code rcon*} fields of {@code config/Essentials/config.json}.
 * <p>
 * Compared to the vanilla implementation it:
 * <ul>
 *     <li>uses the exact same wire protocol and still exposes a
 *     {@link net.minecraft.server.rcon.RconConsoleSource} to command handlers;</li>
 *     <li>sends one RCON packet per {@code sendSystemMessage} as soon as possible instead of
 *     buffering the whole response and flushing it when the command returns;</li>
 *     <li>keeps delivering output produced after the command returned;</li>
 *     <li>uses one command source per connection so output cannot leak between clients;</li>
 *     <li>is configured inside the main Essentials config file instead of
 *     {@code server.properties}.</li>
 * </ul>
 */
public class BetterRcon implements Runnable {
	private static BetterRcon instance;
	private static BetterRconPeers peers;

	private final MinecraftServer server;
	private final String password;
	private final boolean broadcastToAdmins;
	private final ServerSocket socket;
	private final List<BetterRconClient> clients = new CopyOnWriteArrayList<>();
	private volatile boolean running = true;
	private Thread thread;

	private BetterRcon(MinecraftServer server, ServerSocket socket, String password, boolean broadcastToAdmins) {
		this.server = server;
		this.socket = socket;
		this.password = password;
		this.broadcastToAdmins = broadcastToAdmins;
	}

	/** Registers the server lifecycle hooks. Called once from the mod initializer. */
	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> peers = new BetterRconPeers(server));
		ServerLifecycleEvents.SERVER_STARTED.register(BetterRcon::startServer);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			if (peers != null) {
				peers.stop();
				peers = null;
			}
			shutdown();
		});
	}

	public static BetterRconPeers peers() {
		return peers;
	}

	private static void startServer(MinecraftServer server) {
		Config config = Config.config;
		if (!config.rconEnabled) {
			return;
		}
		if (config.rconPassword == null || config.rconPassword.isEmpty()) {
			Essentials.LOGGER.warn("[BetterRCON] No password configured, better RCON disabled!");
			return;
		}
		if (config.rconPort <= 0 || config.rconPort > 65535) {
			Essentials.LOGGER.warn("[BetterRCON] Invalid port {}, better RCON disabled!", config.rconPort);
			return;
		}
		String ip = config.rconIp == null || config.rconIp.isEmpty() ? "0.0.0.0" : config.rconIp;
		try {
			ServerSocket serverSocket = new ServerSocket();
			serverSocket.setReuseAddress(true);
			serverSocket.bind(new InetSocketAddress(InetAddress.getByName(ip), config.rconPort));
			serverSocket.setSoTimeout(500);
			BetterRcon rcon = new BetterRcon(server, serverSocket, config.rconPassword, config.rconBroadcastToAdmins);
			rcon.start();
			instance = rcon;
			Essentials.LOGGER.info("[BetterRCON] Better RCON running on {}:{}", ip, config.rconPort);
		} catch (IOException e) {
			Essentials.LOGGER.error("[BetterRCON] Unable to initialise better RCON on {}:{}", ip, config.rconPort, e);
		}
	}

	private static void shutdown() {
		BetterRcon rcon = instance;
		if (rcon != null) {
			rcon.stop();
			instance = null;
		}
	}

	private void start() {
		this.thread = new Thread(this, "BetterRCON Listener");
		this.thread.setDaemon(true);
		this.thread.start();
	}

	@Override
	public void run() {
		while (this.running) {
			try {
				Socket clientSocket = this.socket.accept();
				BetterRconClient client = new BetterRconClient(this.server, this.password, clientSocket, this.broadcastToAdmins);
				client.start();
				this.clients.add(client);
				this.clients.removeIf(c -> !c.isRunning());
			} catch (SocketTimeoutException ignored) {
				this.clients.removeIf(c -> !c.isRunning());
			} catch (IOException e) {
				if (this.running) {
					Essentials.LOGGER.warn("[BetterRCON] IO exception while accepting clients", e);
				}
			}
		}
	}

	private void stop() {
		this.running = false;
		try {
			this.socket.close();
		} catch (IOException ignored) {
		}
		for (BetterRconClient client : this.clients) {
			client.stop();
		}
		this.clients.clear();
	}
}
