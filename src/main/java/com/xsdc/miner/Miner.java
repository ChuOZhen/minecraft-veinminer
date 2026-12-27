package com.xsdc.miner;

import com.xsdc.miner.chain.ChainKeyState;
import com.xsdc.miner.chain.ChainMiner;
import com.xsdc.miner.command.MinerCommands;
import com.xsdc.miner.config.MinerConfigManager;
import com.xsdc.miner.network.ConfigNetwork;
import com.xsdc.miner.network.ConfigSaveRequestPayload;
import com.xsdc.miner.network.ConfigSaveResultPayload;
import com.xsdc.miner.network.ConfigSnapshotPayload;
import com.xsdc.miner.network.KeyStatePayload;
import com.xsdc.miner.network.OpenConfigRequestPayload;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Miner implements ModInitializer {
	public static final String MOD_ID = "miner";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		PayloadTypeRegistry.clientboundPlay().register(
				ConfigSnapshotPayload.TYPE, ConfigSnapshotPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(
				ConfigSaveResultPayload.TYPE, ConfigSaveResultPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(
				OpenConfigRequestPayload.TYPE, OpenConfigRequestPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(
				ConfigSaveRequestPayload.TYPE, ConfigSaveRequestPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(KeyStatePayload.TYPE, KeyStatePayload.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(KeyStatePayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			ChainKeyState.setHolding(player.getUUID(), payload.holding());
		});
		ServerPlayNetworking.registerGlobalReceiver(OpenConfigRequestPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			context.server().execute(() -> ConfigNetwork.handleOpenRequest(player));
		});
		ServerPlayNetworking.registerGlobalReceiver(ConfigSaveRequestPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			context.server().execute(() -> ConfigNetwork.handleSaveRequest(
					player,
					payload.configJson(),
					payload.baseRevision(),
					payload.force()));
		});

		PlayerBlockBreakEvents.AFTER.register(ChainMiner::onBlockBroken);
		ServerTickEvents.END_SERVER_TICK.register(ChainMiner::tick);

		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			ChainKeyState.clear();
			ChainMiner.clearPending();
			MinerConfigManager.loadForServer();
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ChainMiner.clearPending();
			ChainKeyState.clear();
		});
		ServerPlayConnectionEvents.DISCONNECT.register(
				(handler, server) -> ChainKeyState.remove(handler.getPlayer().getUUID()));
		CommandRegistrationCallback.EVENT.register(
				(dispatcher, registryAccess, environment) -> MinerCommands.register(dispatcher));
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
