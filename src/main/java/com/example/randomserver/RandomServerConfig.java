package com.example.randomserver;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Configuration stored at config/randomserver.json.
 * Auto-created with defaults on first launch.
 */
public class RandomServerConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("randomserver.json");

	public boolean includeMultiplayerList = true;
	public boolean avoidImmediateRepeat = true;
	public boolean showOnTitleScreen = true;
	public boolean showOnMultiplayerScreen = true;
	public boolean showOnPauseScreen = false;
	public String remoteListUrl = "";
	public int remoteTimeoutMs = 4000;
	public List<String> servers = new ArrayList<>();

	public static Path getPath() {
		return CONFIG_PATH;
	}

	public static RandomServerConfig load() {
		if (Files.exists(CONFIG_PATH)) {
			try (Reader reader = Files.newBufferedReader(CONFIG_PATH, StandardCharsets.UTF_8)) {
				RandomServerConfig loaded = GSON.fromJson(reader, RandomServerConfig.class);
				if (loaded != null) {
					if (loaded.servers == null) {
						loaded.servers = new ArrayList<>();
					}
					if (loaded.remoteListUrl == null) {
						loaded.remoteListUrl = "";
					}
					if (loaded.remoteTimeoutMs < 500 || loaded.remoteTimeoutMs > 30000) {
						loaded.remoteTimeoutMs = 4000;
					}
					return loaded;
				}
			} catch (IOException | JsonParseException e) {
				RandomServerClient.LOGGER.warn("Failed to read {}; using defaults.", CONFIG_PATH, e);
			}
		}

		RandomServerConfig defaults = new RandomServerConfig();
		defaults.save();
		return defaults;
	}

	public void save() {
		try {
			Files.createDirectories(CONFIG_PATH.getParent());
			try (Writer writer = Files.newBufferedWriter(CONFIG_PATH, StandardCharsets.UTF_8)) {
				GSON.toJson(this, writer);
			}
		} catch (IOException e) {
			RandomServerClient.LOGGER.warn("Failed to write {}.", CONFIG_PATH, e);
		}
	}
}
