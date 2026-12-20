package com.example.randomserver;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Builds the candidate server pool from local config, saved Multiplayer servers,
 * and an optional remote URL, then connects directly to a random entry.
 */
public final class RandomServerPicker {
	private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
		.followRedirects(HttpClient.Redirect.NORMAL)
		.build();

	private static String lastConnectedAddress = "";
	private static volatile boolean connecting = false;

	private RandomServerPicker() {
	}

	public static boolean isConnecting() {
		return connecting;
	}

	public static void connectAsync(Screen parent) {
		if (connecting) {
			return;
		}
		connecting = true;

		Minecraft client = Minecraft.getInstance();
		RandomServerConfig config = RandomServerConfig.load();
		RandomServerClient.setConfig(config);

		// Collect local and saved Multiplayer entries on the client thread first.
		Map<String, String> pool = new LinkedHashMap<>();

		if (config.includeMultiplayerList) {
			try {
				ServerList serverList = new ServerList(client);
				serverList.load();
				for (int i = 0; i < serverList.size(); i++) {
					ServerData info = serverList.get(i);
					addCandidate(pool, info != null ? info.ip : null);
				}
			} catch (Exception e) {
				RandomServerClient.LOGGER.warn("Could not read Multiplayer server list.", e);
			}
		}

		for (String entry : config.servers) {
			addCandidate(pool, entry);
		}

		String remoteUrl = config.remoteListUrl.trim();
		if (remoteUrl.isEmpty()) {
			finishAndConnect(client, parent, config, new ArrayList<>(pool.values()), null);
			return;
		}

		// Fetch remote list off the render thread so the UI never freezes.
		CompletableFuture
			.supplyAsync(() -> fetchRemoteAddresses(remoteUrl, config.remoteTimeoutMs))
			.whenComplete((remoteEntries, error) -> client.execute(() -> {
				String fetchError = null;
				if (error != null) {
					fetchError = error.getMessage();
					RandomServerClient.LOGGER.warn("Failed to fetch remote server list from {}", remoteUrl, error);
				} else if (remoteEntries != null) {
					for (String entry : remoteEntries) {
						addCandidate(pool, entry);
					}
				}
				finishAndConnect(client, parent, config, new ArrayList<>(pool.values()), fetchError);
			}));
	}

	private static void finishAndConnect(
		Minecraft client,
		Screen parent,
		RandomServerConfig config,
		List<String> candidates,
		String fetchError
	) {
		connecting = false;

		if (candidates.isEmpty()) {
			Component message = (fetchError != null && !fetchError.isBlank())
				? Component.translatable("randomserver.error.fetch", fetchError)
				: Component.translatable("randomserver.error.empty");
			client.gui.setScreen(new RandomServerErrorScreen(parent, message));
			return;
		}

		String chosen = pickRandom(candidates, config.avoidImmediateRepeat);
		if (!ServerAddress.isValidAddress(chosen)) {
			RandomServerClient.LOGGER.warn("Invalid server address selected: {}", chosen);
			client.gui.setScreen(new RandomServerErrorScreen(parent, Component.translatable("randomserver.error.invalid")));
			return;
		}

		lastConnectedAddress = chosen.toLowerCase(Locale.ROOT);
		ServerAddress serverAddress = ServerAddress.parseString(chosen);
		ServerData serverData = new ServerData(
			"Random Server (" + chosen + ")",
			chosen,
			ServerData.Type.OTHER
		);

		RandomServerClient.LOGGER.info("Connecting to random server: {}", chosen);

		// If triggered from an active world (pause menu), disconnect cleanly first
		// and return to the Title Screen if the next connection fails.
		Screen connectParent = parent;
		if (client.level != null) {
			connectParent = new TitleScreen();
			client.disconnect(connectParent, false);
		}

		ConnectScreen.startConnecting(connectParent, client, serverAddress, serverData, false, null);
	}

	private static String pickRandom(List<String> candidates, boolean avoidImmediateRepeat) {
		if (candidates.size() == 1 || !avoidImmediateRepeat || lastConnectedAddress.isEmpty()) {
			return candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
		}

		List<String> filtered = new ArrayList<>(candidates.size());
		for (String entry : candidates) {
			if (!entry.equalsIgnoreCase(lastConnectedAddress)) {
				filtered.add(entry);
			}
		}

		List<String> source = filtered.isEmpty() ? candidates : filtered;
		return source.get(ThreadLocalRandom.current().nextInt(source.size()));
	}

	private static List<String> fetchRemoteAddresses(String url, int timeoutMs) {
		URI uri = URI.create(url);
		String scheme = uri.getScheme();
		if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
			throw new IllegalArgumentException("Only http/https URLs are supported.");
		}

		HttpRequest request = HttpRequest.newBuilder(uri)
			.timeout(Duration.ofMillis(timeoutMs))
			.header("Accept", "application/json, text/plain")
			.header("User-Agent", "RandomServerFabricMod/1.0")
			.GET()
			.build();

		try {
			HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() < 200 || response.statusCode() >= 300) {
				throw new IllegalStateException("HTTP " + response.statusCode());
			}
			return parseResponseBody(response.body());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new RuntimeException("Request interrupted", e);
		} catch (Exception e) {
			throw new RuntimeException(e.getMessage() != null ? e.getMessage() : "Connection failed", e);
		}
	}

	private static List<String> parseResponseBody(String body) {
		List<String> results = new ArrayList<>();
		if (body == null || body.isBlank()) {
			return results;
		}

		String trimmed = body.trim();
		if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
			JsonElement root = JsonParser.parseString(trimmed);
			if (root.isJsonArray()) {
				extractFromJsonArray(root.getAsJsonArray(), results);
			} else if (root.isJsonObject()) {
				JsonObject obj = root.getAsJsonObject();
				if (obj.has("servers") && obj.get("servers").isJsonArray()) {
					extractFromJsonArray(obj.getAsJsonArray("servers"), results);
				}
			}
			return results;
		}

		// Plain text fallback: one host or host:port per line.
		for (String line : trimmed.split("\\R")) {
			String cleaned = line.trim();
			if (!cleaned.isEmpty() && !cleaned.startsWith("#")) {
				results.add(cleaned);
			}
		}
		return results;
	}

	private static void extractFromJsonArray(JsonArray array, List<String> results) {
		for (JsonElement element : array) {
			if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
				results.add(element.getAsString());
			} else if (element.isJsonObject()) {
				JsonObject entry = element.getAsJsonObject();
				if (entry.has("address") && entry.get("address").isJsonPrimitive()) {
					results.add(entry.get("address").getAsString());
				} else if (entry.has("ip") && entry.get("ip").isJsonPrimitive()) {
					results.add(entry.get("ip").getAsString());
				}
			}
		}
	}

	private static void addCandidate(Map<String, String> pool, String raw) {
		if (raw == null) {
			return;
		}
		String trimmed = raw.trim();
		if (trimmed.isEmpty()) {
			return;
		}
		pool.putIfAbsent(trimmed.toLowerCase(Locale.ROOT), trimmed);
	}
}
