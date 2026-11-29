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
import net.minecraft.server.players.NameAndId;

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

	private record XuidResponse(String xuid) {}

	public CompletableFuture<NameAndId> resolve(String identifier, String prefix) {
		if (prefix == null) {
			throw new IllegalArgumentException("fwhitelistUsernamePrefix must not be null");
		}
		UUID uuid;
		try {
			uuid = UUID.fromString(identifier);
		} catch (IllegalArgumentException ex) {
			return resolveGamertag(identifier, prefix);
		}
		NameAndId cached = BedrockProfileCache.cache.get(uuid);
		return CompletableFuture.completedFuture(cached != null ? cached : new NameAndId(uuid, "unknown"));
	}

	private CompletableFuture<NameAndId> resolveGamertag(String identifier, String prefix) {
		boolean prefixed = identifier.startsWith(prefix);
		String gamertag = prefixed ? identifier.substring(prefix.length()) : identifier;
		NameAndId cached = BedrockProfileCache.cache.get(gamertag, prefix);
		if (cached != null) {
			return CompletableFuture.completedFuture(cached);
		} else if (!prefixed) {
			return CompletableFuture.failedFuture(new PlayerNotFoundException("Identifier does not start with the required prefix"));
		}
		String name = prefix + gamertag;
		String encoded = URLEncoder.encode(gamertag, StandardCharsets.UTF_8).replace("+", "%20");
		HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint + encoded))
				.timeout(Duration.ofSeconds(15)).header("Accept", "application/json").GET().build();
		return client.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
				.thenApply(response -> {
					try {
						return new NameAndId(new UUID(0, parseXuid(response.statusCode(), response.body())), name);
					} catch (IOException ex) {
						throw new CompletionException(ex);
					}
				});
	}

	static long parseXuid(int status, String body) throws IOException {
		if (status != 200) {
			throw new PlayerNotFoundException("Geyser Global API returned status: " + status + ", body: " + body);
		}
		try {
			XuidResponse response = GSON.fromJson(body, XuidResponse.class);
			if (response == null || response.xuid() == null) {
				throw new IOException("Geyser Global API response has no valid xuid, raw body: " + body);
			}
			long value = Long.parseLong(response.xuid());
			if (value <= 0) {
				throw new IOException("Geyser Global API returned a non-positive xuid, raw body: " + body);
			}
			return value;
		} catch (JsonParseException | NumberFormatException ex) {
			throw new IOException("Geyser Global API returned an invalid xuid response, raw body: " + body, ex);
		}
	}

	public static class PlayerNotFoundException extends IOException {
		public PlayerNotFoundException(String message) {
			super(message);
		}
	}
}
