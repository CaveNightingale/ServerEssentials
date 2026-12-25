package io.github.cavenightingale.essentials.utils;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.google.gson.JsonParseException;

import io.github.cavenightingale.essentials.Essentials;
import io.github.cavenightingale.essentials.rcon.BetterRconPear;
import static io.github.cavenightingale.essentials.Essentials.LOGGER;

public class Config {
	public static Config config = loadConfig();

	public static Config loadConfig() {
		Config loaded = load(Config.class, "config");
		if (loaded.runOnPermissionLevel < 0) {
			LOGGER.warn("Invalid runOnPermissionLevel {}: run-on is disabled", loaded.runOnPermissionLevel);
		}
		if (loaded.quickMenu == null || loaded.quickMenuWithTpask == null) {
			Config defaults = new Config();
			loaded.quickMenu = Objects.requireNonNullElse(loaded.quickMenu, defaults.quickMenu);
			loaded.quickMenuWithTpask = Objects.requireNonNullElse(loaded.quickMenuWithTpask, defaults.quickMenuWithTpask);
		}
		return loaded;
	}

	public static void reload() {
		Config loaded = loadConfig();
		// These features register commands and lifecycle hooks at startup.
		loaded.taskEnabled = config.taskEnabled;
		loaded.guiEnabled = config.guiEnabled;
		loaded.floodgateFixEnabled = config.floodgateFixEnabled;
		loaded.fwhitelistEnabled = config.fwhitelistEnabled;
		// The Java quick actions are registered from these lists at startup.
		loaded.quickMenu = config.quickMenu;
		loaded.quickMenuWithTpask = config.quickMenuWithTpask;
		config = loaded;
	}

	public static Path exportCurrent() throws IOException {
		Path directory = Files.createDirectories(Path.of("config", "Essentials"));
		Path target = directory.resolve("config.json.default");
		Path temporary = Files.createTempFile(directory, "config-", ".tmp");
		try {
			try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
				Essentials.GSON.toJson(config, writer);
			}
			return Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
		} finally {
			Files.deleteIfExists(temporary);
		}
	}

	public static <T> T load(Class<T> type, String jsonName, String prefix) {
		File parent = new File("config/Essentials" + prefix);
		parent.mkdirs();
		try(Reader reader = new BufferedReader(new FileReader(new File(parent, jsonName + ".json"), StandardCharsets.UTF_8))) {
			return Objects.requireNonNull(Essentials.GSON.fromJson(reader, type));
		} catch (IOException | NullPointerException | JsonParseException ex) {
			if(!(ex instanceof FileNotFoundException)) // if the file does not exist, we just create file sliently
				LOGGER.error("Cannot load " + jsonName + ", save a new one", ex);
			try {
				if(!(ex instanceof FileNotFoundException))
					Files.move(new File(parent, jsonName + ".json").toPath(), new File(parent, jsonName + ".json.old").toPath());
				try(Writer writer = new BufferedWriter(new FileWriter(new File(parent, jsonName + ".json"), StandardCharsets.UTF_8))) {
					T config1 = type.getConstructor().newInstance();
					Essentials.GSON.toJson(config1, writer);
					return config1;
				}
			} catch (IOException | IllegalAccessException | InstantiationException | NoSuchMethodException |
			         InvocationTargetException e) {
				LOGGER.error("Cannot save a new " + jsonName, ex);
				try {
					return type.getConstructor().newInstance();
				} catch (InstantiationException | IllegalAccessException | NoSuchMethodException |
				         InvocationTargetException exc) {
					throw new RuntimeException(exc);
				}
			}
		}
	}

	public static <T> T load(Class<T> type, String jsonName) {
		return load(type, jsonName, "");
	}

	public static void save(Object source, String jsonName, String prefix) {
		File parent = new File("config/Essentials" + prefix);
		parent.mkdirs();
		try(Writer writer = new BufferedWriter(new FileWriter(new File(parent, jsonName + ".json"), StandardCharsets.UTF_8))) {
			Essentials.GSON.toJson(source, writer);
		} catch (IOException ex) {
			LOGGER.error("Failed to save player data", ex);
		}
	}

	public static void save(Object source, String jsonName) {
		save(source, jsonName, "");
	}

	public boolean sitEnabled = true;

	public boolean dropSkullOnDeath = true;

	/** Enables the task board and /task. Requires a server restart. */
	public boolean taskEnabled = false;

	/** Enables the ServerEssentials dialog menus. Requires a server restart. */
	public boolean guiEnabled = false;

	/** Enables the Geyser Global API based whitelist command polyfill. Requires a server restart. */
	public boolean floodgateFixEnabled = false;

	public boolean fwhitelistEnabled = false;

	public String fwhitelistUsernamePrefix = ".";

	/** Whether the better RCON server should be started together with the server. */
	public boolean rconEnabled = false;

	/** The address the better RCON server binds to. Use 0.0.0.0 to listen on every interface. */
	public String rconIp = "0.0.0.0";

	/** The TCP port the better RCON server listens on. */
	public int rconPort = 25575;

	/** The password required by the better RCON server. An empty password disables it. */
	public String rconPassword = "";

	/** Whether better RCON command output should also be broadcast to in-game admins. */
	public boolean rconBroadcastToAdmins = false;

	public Map<String, BetterRconPear> adjacentServers = Map.of();

	/** Minimum OP level (0-4). Use 5 or higher to disable run-on. */
	public int runOnPermissionLevel = 2;

	public List<QuickMenuEntry> quickMenu;

	public List<QuickMenuEntry> quickMenuWithTpask;

	public Config() {
		ServerTranslation defaults = new ServerTranslation();
		quickMenu = List.of(
				new QuickMenuEntry(defaults.guiLocations.formatAsString(), "/serveressentials gui open locations"),
				new QuickMenuEntry(defaults.guiTransfers.formatAsString(), "/serveressentials gui open transfers"),
				new QuickMenuEntry(defaults.guiInventories.formatAsString(), "/serveressentials gui open inventories"),
				new QuickMenuEntry(defaults.guiUtilities.formatAsString(), "/serveressentials gui open utilities"),
				new QuickMenuEntry(defaults.guiManual.formatAsString(), "/serveressentials gui open manual"));
		List<QuickMenuEntry> withTpask = new ArrayList<>();
		withTpask.add(new QuickMenuEntry(defaults.guiQuickAcceptRequest.formatAsString(), "/tpaccept"));
		withTpask.add(new QuickMenuEntry(defaults.guiQuickDenyRequest.formatAsString(), "/tpdeny"));
		withTpask.addAll(quickMenu);
		quickMenuWithTpask = List.copyOf(withTpask);
	}

	public record QuickMenuEntry(String label, String command) {}
}
