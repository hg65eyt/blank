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
 * Builds the candidate server pool from the public server directory API (by default),
 * plus optional local config and saved Multiplayer servers, then connects directly to a random entry.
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

		// Collect local and (optionally) saved Multiplayer entries on the client thread first.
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

		// Fetch remote public servers off the render thread so the UI never freezes.
		CompletableFuture
			.supplyAsync(() -> fetchRemoteAddresses(remoteUrl, config.remoteTimeoutMs, config.onlyOnlineRemoteServers))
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

	private static List<String> fetchRemoteAddresses(String url, int timeoutMs, boolean onlyOnline) {
		String body = httpGet(url, timeoutMs);
		List<String> results = parseResponseBody(body, onlyOnline);

		// If the API is paginated (like minecraftserve.rs/api/servers), try one random extra page
		// so players aren't limited to just the first page of top-voted servers.
		int totalPages = extractTotalPages(body);
		if (totalPages > 1 && !url.contains("page=")) {
			int randomPage = ThreadLocalRandom.current().nextInt(2, totalPages + 1);
			String pagedUrl = url + (url.contains("?") ? "&" : "?") + "page=" + randomPage;
			try {
				String pageBody = httpGet(pagedUrl, timeoutMs);
				List<String> pageResults = parseResponseBody(pageBody, onlyOnline);
				if (!pageResults.isEmpty()) {
					results.addAll(pageResults);
				}
			} catch (Exception e) {
				RandomServerClient.LOGGER.debug("Optional random page fetch skipped ({}): {}", pagedUrl, e.getMessage());
			}
		}

		return results;
	}

	private static String httpGet(String url, int timeoutMs) {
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
			return response.body();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new RuntimeException("Request interrupted", e);
		} catch (Exception e) {
			throw new RuntimeException(e.getMessage() != null ? e.getMessage() : "Connection failed", e);
		}
	}

	private static int extractTotalPages(String body) {
		if (body == null || body.isBlank()) {
			return 1;
		}
		String trimmed = body.trim();
		if (!trimmed.startsWith("{")) {
			return 1;
		}
		try {
			JsonObject obj = JsonParser.parseString(trimmed).getAsJsonObject();
			if (obj.has("pages") && obj.get("pages").isJsonPrimitive()) {
				return Math.max(1, obj.get("pages").getAsInt());
			}
		} catch (Exception ignored) {
		}
		return 1;
	}

	private static List<String> parseResponseBody(String body, boolean onlyOnline) {
		List<String> results = new ArrayList<>();
		if (body == null || body.isBlank()) {
			return results;
		}

		String trimmed = body.trim();
		if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
			JsonElement root = JsonParser.parseString(trimmed);
			if (root.isJsonArray()) {
				extractFromJsonArray(root.getAsJsonArray(), results, onlyOnline);
			} else if (root.isJsonObject()) {
				JsonObject obj = root.getAsJsonObject();
				if (obj.has("servers") && obj.get("servers").isJsonArray()) {
					extractFromJsonArray(obj.getAsJsonArray("servers"), results, onlyOnline);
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

	private static void extractFromJsonArray(JsonArray array, List<String> results, boolean onlyOnline) {
		for (JsonElement element : array) {
			if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
				results.add(element.getAsString());
			} else if (element.isJsonObject()) {
				JsonObject entry = element.getAsJsonObject();

				// Skip Bedrock entries when the directory includes edition info.
				if (entry.has("edition") && entry.get("edition").isJsonPrimitive()) {
					String edition = entry.get("edition").getAsString();
					if (!edition.equalsIgnoreCase("java")) {
						continue;
					}
				}

				// Skip offline servers when requested and status is provided.
				if (onlyOnline && entry.has("online") && entry.get("online").isJsonPrimitive()) {
					if (!entry.get("online").getAsBoolean()) {
						continue;
					}
				}

				String address = null;
				if (entry.has("host") && entry.get("host").isJsonPrimitive()) {
					String host = entry.get("host").getAsString().trim();
					if (!host.isEmpty()) {
						if (entry.has("port") && entry.get("port").isJsonPrimitive()) {
							int port = entry.get("port").getAsInt();
							address = (port > 0 && port != 25565) ? host + ":" + port : host;
						} else {
							address = host;
						}
					}
				} else if (entry.has("address") && entry.get("address").isJsonPrimitive()) {
					address = entry.get("address").getAsString();
				} else if (entry.has("ip") && entry.get("ip").isJsonPrimitive()) {
					address = entry.get("ip").getAsString();
				}

				if (address != null && !address.isBlank()) {
					results.add(address.trim());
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
