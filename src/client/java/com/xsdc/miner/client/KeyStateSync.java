package com.xsdc.miner.client;

import com.xsdc.miner.network.KeyStatePayload;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;

/**
 * Sends hold/release changes of the chain-mining key to the server. Sending at
 * the start of the client tick makes the state packet precede any block-break
 * packet generated later in the same tick.
 */
@Environment(EnvType.CLIENT)
public final class KeyStateSync {
	private static ClientPacketListener lastConnection;
	private static Boolean lastSent;

	private KeyStateSync() {
	}

	public static void onStartClientTick(Minecraft client) {
		ClientPacketListener connection = client.getConnection();
		if (connection != lastConnection) {
			lastConnection = connection;
			lastSent = null;
		}
		if (connection == null || client.player == null) {
			lastSent = null;
			return;
		}

		KeyMapping key = MinerClient.chainKey();
		boolean holding = key != null && key.isDown();
		if (!ClientPlayNetworking.canSend(KeyStatePayload.TYPE)) {
			lastSent = null;
			return;
		}
		if (lastSent == null || lastSent != holding) {
			ClientPlayNetworking.send(new KeyStatePayload(holding));
			lastSent = holding;
		}
	}
}
