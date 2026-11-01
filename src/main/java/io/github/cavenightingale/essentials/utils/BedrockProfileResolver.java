package io.github.cavenightingale.essentials.utils;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import com.google.gson.JsonParseException;

import static io.github.cavenightingale.essentials.Essentials.GSON;

public class BedrockProfileResolver {
	private final HttpClient client;
	private final URI endpoint;

	public BedrockProfileResolver() {
		this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(),
				URI.create("https://api.geysermc.org/v2/xbox/xuid/"));
	}

	BedrockProfileResolver(HttpClient client, URI endpoint) {
		this.client = client;
		this.endpoint = endpoint;
	}

	public record Profile(UUID uuid, String name) {}

	private record XuidResponse(String xuid) {}

	public CompletableFuture<Profile> resolve(String identifier, String prefix) {
		if (prefix == null) {
			throw new IllegalArgumentException("fwhitelistUsernamePrefix must not be null");
		}
		UUID uuid;
		try {
			uuid = UUID.fromString(identifier);
		} catch (IllegalArgumentException ex) {
			return resolveGamertag(identifier, prefix);
		}
		return CompletableFuture.completedFuture(new Profile(uuid, "unknown"));
	}

	private CompletableFuture<Profile> resolveGamertag(String identifier, String prefix) {
		String gamertag = identifier.startsWith(prefix) ? identifier.substring(prefix.length()) : identifier;
		String name = prefix + gamertag;
		String encoded = URLEncoder.encode(gamertag, StandardCharsets.UTF_8).replace("+", "%20");
		HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint + encoded))
				.timeout(Duration.ofSeconds(15)).header("Accept", "application/json").GET().build();
		return client.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
				.thenApply(response -> {
					try {
						return new Profile(new UUID(0, parseXuid(response.statusCode(), response.body())), name);
					} catch (IOException ex) {
						throw new CompletionException(ex);
					}
				});
	}

	static long parseXuid(int status, String body) throws IOException {
		if (status == 404) {
			throw new PlayerNotFoundException();
		} else if (status != 200) {
			throw new IOException("Geyser Global API returned HTTP " + status);
		}
		try {
			XuidResponse response = GSON.fromJson(body, XuidResponse.class);
			if (response == null || response.xuid() == null) {
				throw new IOException("Geyser Global API response has no valid xuid");
			}
			long value = Long.parseLong(response.xuid());
			if (value <= 0) {
				throw new IOException("Geyser Global API returned a non-positive xuid");
			}
			return value;
		} catch (JsonParseException | NumberFormatException ex) {
			throw new IOException("Geyser Global API returned an invalid xuid response", ex);
		}
	}

	public static class PlayerNotFoundException extends IOException {
		public PlayerNotFoundException() {
			super("Xbox player not found");
		}
	}
}
