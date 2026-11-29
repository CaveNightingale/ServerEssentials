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
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.google.gson.JsonParseException;

import io.github.cavenightingale.essentials.Essentials;
import io.github.cavenightingale.essentials.rcon.BetterRconPear;
import static io.github.cavenightingale.essentials.Essentials.LOGGER;

public class Config {
	public static Config config = load(Config.class, "config");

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

	/** Enables the Geyser Global API based whitelist command polyfill. Requires a server restart. */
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

	public int runOnPermissionLevel = 2;

	public List<QuickMenuEntry> quickMenu;

	public List<QuickMenuEntry> quickMenuWithTpask;

	public record QuickMenuEntry(String label, String command) {}
}
