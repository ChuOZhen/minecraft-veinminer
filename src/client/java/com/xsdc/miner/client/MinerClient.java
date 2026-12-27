package com.xsdc.miner.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.xsdc.miner.Miner;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

@Environment(EnvType.CLIENT)
public class MinerClient implements ClientModInitializer {
	private static KeyMapping chainKey;
	private static KeyMapping configKey;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(Miner.id("main"));
		chainKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.miner.chain", InputConstants.KEY_GRAVE, category));
		// O is the vanilla "Friends" key in 26.4.1, so the config key uses K.
		// A new binding id also avoids inheriting an old conflicting O binding.
		configKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.miner.open_config", InputConstants.KEY_K, category));
		ClientTickEvents.START_CLIENT_TICK.register(KeyStateSync::onStartClientTick);
		ClientTickEvents.END_CLIENT_TICK.register(ConfigClient::onEndClientTick);
		ConfigClient.register();
	}

	public static KeyMapping chainKey() {
		return chainKey;
	}

	public static KeyMapping configKey() {
		return configKey;
	}
}
