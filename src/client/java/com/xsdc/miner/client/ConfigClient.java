package com.xsdc.miner.client;

import com.xsdc.miner.client.gui.MinerConfigScreen;
import com.xsdc.miner.network.ConfigSaveResultPayload;
import com.xsdc.miner.network.ConfigSnapshotPayload;
import com.xsdc.miner.network.OpenConfigRequestPayload;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * Client-side glue between the configuration keybinding, the configuration
 * screen and the configuration network packets.
 */
@Environment(EnvType.CLIENT)
public final class ConfigClient {
	private ConfigClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(ConfigSnapshotPayload.TYPE, (payload, context) -> {
			Minecraft client = context.client();
			client.execute(() -> {
				if (client.player == null || client.gui.screen() != null) {
					return;
				}
				client.setScreenAndShow(new MinerConfigScreen(
						payload.configJson(),
						payload.canEdit(),
						payload.revision()));
			});
		});

		ClientPlayNetworking.registerGlobalReceiver(ConfigSaveResultPayload.TYPE, (payload, context) -> {
			Minecraft client = context.client();
			client.execute(() -> {
				if (client.gui.screen() instanceof MinerConfigScreen screen) {
					screen.onSaveResult(payload);
				}
			});
		});
	}

	public static void onEndClientTick(Minecraft client) {
		KeyMapping key = MinerClient.configKey();
		if (key == null) {
			return;
		}
		while (key.consumeClick()) {
			requestOpen(client);
		}
	}

	private static void requestOpen(Minecraft client) {
		if (client.player == null || client.getConnection() == null || client.gui.screen() != null) {
			return;
		}
		if (!ClientPlayNetworking.canSend(OpenConfigRequestPayload.TYPE)) {
			return;
		}
		ClientPlayNetworking.send(new OpenConfigRequestPayload());
	}
}
