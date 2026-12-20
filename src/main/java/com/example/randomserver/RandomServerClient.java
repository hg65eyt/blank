package com.example.randomserver;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.gui.screens.Screen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RandomServerClient implements ClientModInitializer {
	public static final String MOD_ID = "randomserver";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static RandomServerConfig config = new RandomServerConfig();

	@Override
	public void onInitializeClient() {
		config = RandomServerConfig.load();
		LOGGER.info("Random Server mod initialized. Config path: {}", RandomServerConfig.getPath());
	}

	public static RandomServerConfig getConfig() {
		return config;
	}

	public static void setConfig(RandomServerConfig updated) {
		if (updated != null) {
			config = updated;
		}
	}

	public static void connectToRandomServer(Screen parent) {
		RandomServerPicker.connectAsync(parent);
	}
}
