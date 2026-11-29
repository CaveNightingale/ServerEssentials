package io.github.cavenightingale.essentials.utils;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import io.github.cavenightingale.essentials.mixin.PlayerListMixin;
import net.minecraft.network.chat.Component;
import net.minecraft.server.players.NameAndId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import static io.github.cavenightingale.essentials.Essentials.GSON;
import static org.junit.jupiter.api.Assertions.*;

class BedrockProfileCacheTest {
	private record XuidResponse(long xuid) {}

	@AfterEach
	void flushGlobalCache() {
		BedrockProfileCache.cache.flush();
	}

	@Test
	void recordsAttemptBeforeAdmissionWithoutChangingItsResult() {
		UUID uuid = new UUID(0, 101);
		var callback = new CallbackInfoReturnable<Component>("canPlayerLogin", false);
		new PlayerListMixin().cacheBedrockProfile(new InetSocketAddress("127.0.0.1", 12345),
				new NameAndId(uuid, ".AttemptedPlayer"), callback);
		assertEquals(new NameAndId(uuid, ".AttemptedPlayer"),
				BedrockProfileCache.cache.get(uuid));
		assertFalse(callback.isCancelled());
		assertNull(callback.getReturnValue());
		UUID javaUuid = new UUID(1, 101);
		new PlayerListMixin().cacheBedrockProfile(new InetSocketAddress("127.0.0.1", 12345),
				new NameAndId(javaUuid, "JavaPlayer"), callback);
		assertNull(BedrockProfileCache.cache.get(javaUuid));
	}

	@Test
	void persistsProfilesAndReplacesRenamedOrReassignedNames() {
		BedrockProfileCache cache = new BedrockProfileCache();
		UUID uuid = new UUID(0, 201);
		cache.remember(uuid, ".OldName");
		cache.remember(uuid, ".CurrentName");
		cache.remember(new UUID(1, 202), ".JavaPlayer");
		cache.flush();
		BedrockProfileCache reloaded = Config.load(BedrockProfileCache.class, "bedrock-profiles");
		assertNull(reloaded.get("OldName", "."));
		assertNull(reloaded.get("JavaPlayer", "."));
		assertEquals(new NameAndId(uuid, ".CurrentName"), reloaded.get("currentname", "."));
		UUID replacement = new UUID(0, 203);
		reloaded.remember(replacement, ".CURRENTNAME");
		assertNull(reloaded.get(uuid));
		assertEquals(replacement, reloaded.get("CurrentName", ".").id());
		reloaded.flush();
	}

	@Test
	void backgroundSaveUsesImmutableCopiesCreatedBeforeSubmission() throws Exception {
		BedrockProfileCache.cache.flush();
		CountDownLatch saving = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		AtomicReference<Thread> writer = new AtomicReference<>();
		List<Map<UUID, String>> snapshots = new ArrayList<>();
		AtomicReference<Map<UUID, String>> firstSnapshot = new AtomicReference<>();
		BedrockProfileCache cache = new BedrockProfileCache() {
			@Override
			protected void saveSnapshot(Map<UUID, String> snapshot) {
				writer.set(Thread.currentThread());
				snapshots.add(snapshot);
				firstSnapshot.compareAndSet(null, snapshot);
				saving.countDown();
				try {
					if (!release.await(5, TimeUnit.SECONDS)) {
						throw new AssertionError("Timed out waiting to release the background writer");
					}
				} catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
					throw new AssertionError(ex);
				}
				super.saveSnapshot(snapshot);
			}
		};
		UUID uuid = new UUID(0, 501);
		try {
			cache.remember(uuid, ".InitialName");
			assertTrue(saving.await(5, TimeUnit.SECONDS));
			assertNotEquals(Thread.currentThread(), writer.get());
			assertEquals(new NameAndId(uuid, ".InitialName"), cache.get(uuid));
			cache.remember(uuid, ".LatestName");
			assertEquals(new NameAndId(uuid, ".LatestName"), cache.get(uuid));
			assertEquals(".InitialName", firstSnapshot.get().get(uuid));
			assertThrows(UnsupportedOperationException.class,
					() -> firstSnapshot.get().put(uuid, ".Changed"));
		} finally {
			release.countDown();
			cache.flush();
		}
		assertEquals(List.of(Map.of(uuid, ".InitialName"), Map.of(uuid, ".LatestName")), snapshots);
		BedrockProfileCache reloaded = Config.load(BedrockProfileCache.class, "bedrock-profiles");
		assertEquals(new NameAndId(uuid, ".LatestName"), reloaded.get(uuid));
		assertNull(reloaded.get("InitialName", "."));
	}

	@Test
	void usesCachedLoginNamesAndUuidBeforeApiAndFallsBackOnMiss() throws Exception {
		AtomicInteger requests = new AtomicInteger();
		AtomicReference<String> path = new AtomicReference<>();
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/xuid/", exchange -> {
			requests.incrementAndGet();
			path.set(exchange.getRequestURI().getRawPath());
			byte[] body = GSON.toJson(new XuidResponse(301)).getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(200, body.length);
			try (var output = exchange.getResponseBody()) {
				output.write(body);
			}
		});
		server.start();
		try (HttpClient client = HttpClient.newHttpClient()) {
			UUID uuid = new UUID(0, 302);
			BedrockProfileCache.cache.remember(uuid, ".Cached_Player");
			BedrockProfileResolver resolver = new BedrockProfileResolver(client,
					URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/xuid/"));
			var expected = new NameAndId(uuid, ".Cached_Player");
			for (String identifier : new String[] {".Cached_Player", "Cached_Player", "cached_player", uuid.toString()}) {
				assertEquals(expected, resolver.resolve(identifier, ".").get(5, TimeUnit.SECONDS));
			}
			assertEquals(0, requests.get());
			var missingPrefix = assertThrows(ExecutionException.class,
					() -> resolver.resolve("Unseen Player", ".").get(5, TimeUnit.SECONDS));
			assertInstanceOf(BedrockProfileResolver.PlayerNotFoundException.class, missingPrefix.getCause());
			assertEquals(0, requests.get());
			assertEquals(new NameAndId(new UUID(0, 301), ".Unseen Player"),
					resolver.resolve(".Unseen Player", ".").get(5, TimeUnit.SECONDS));
			assertEquals(1, requests.get());
			assertEquals("/xuid/Unseen%20Player", path.get());
			assertEquals(new NameAndId(new UUID(0, 303), "unknown"),
					resolver.resolve(new UUID(0, 303).toString(), ".").get(5, TimeUnit.SECONDS));
			assertEquals(1, requests.get());
		} finally {
			server.stop(0);
		}
	}

	@Test
	void cacheStillWorksWhenApiIsUnavailableAndMissReportsFailure() throws Exception {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			exchange.sendResponseHeaders(503, -1);
			exchange.close();
		});
		server.start();
		try (HttpClient client = HttpClient.newHttpClient()) {
			UUID uuid = new UUID(0, 401);
			BedrockProfileCache.cache.remember(uuid, ".OfflineApiPlayer");
			BedrockProfileResolver resolver = new BedrockProfileResolver(client,
					URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/"));
			assertEquals(uuid, resolver.resolve("OfflineApiPlayer", ".").get(5, TimeUnit.SECONDS).id());
			var error = assertThrows(ExecutionException.class,
					() -> resolver.resolve(".NotCached", ".").get(5, TimeUnit.SECONDS));
			assertInstanceOf(java.io.IOException.class, error.getCause());
		} finally {
			server.stop(0);
		}
	}
}
