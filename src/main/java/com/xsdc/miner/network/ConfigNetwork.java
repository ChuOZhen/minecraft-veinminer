package com.xsdc.miner.network;

import java.io.IOException;
import java.util.List;

import com.mojang.authlib.GameProfile;
import com.xsdc.miner.Miner;
import com.xsdc.miner.config.MinerConfig;
import com.xsdc.miner.config.MinerConfigCodec;
import com.xsdc.miner.config.MinerConfigManager;
import com.xsdc.miner.config.MinerConfigManager.ActiveConfig;
import com.xsdc.miner.config.MinerConfigManager.ConfigConflictException;
import com.xsdc.miner.config.MinerConfigManager.InvalidEntriesException;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

/**
 * Server-side handlers for the configuration screen protocol.
 */
public final class ConfigNetwork {
	private static final String MESSAGE_SAVED = "gui.miner.saved";
	private static final String ERROR_NO_PERMISSION = "gui.miner.error.no_permission";
	private static final String ERROR_INVALID_CONFIG = "gui.miner.error.invalid_config";
	private static final String ERROR_INVALID_WHITELIST = "gui.miner.error.invalid_whitelist";
	private static final String ERROR_INVALID_EXCLUDED = "gui.miner.error.invalid_excluded";
	private static final String ERROR_CONFLICT = "gui.miner.error.conflict";
	private static final String ERROR_IO = "gui.miner.error.io";

	private ConfigNetwork() {
	}

	public static void handleOpenRequest(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		if (server.getPlayerList().getPlayer(player.getUUID()) != player) {
			return;
		}

		ActiveConfig active = MinerConfigManager.active();
		if (active == null) {
			MinerConfigManager.loadForServer();
			active = MinerConfigManager.active();
		}
		if (active == null) {
			return;
		}

		ServerPlayNetworking.send(player, new ConfigSnapshotPayload(
				MinerConfigCodec.toJson(active.config()),
				canEdit(player),
				active.revision()));
	}

	public static void handleSaveRequest(ServerPlayer player, String configJson, long baseRevision, boolean force) {
		MinecraftServer server = player.level().getServer();
		if (server.getPlayerList().getPlayer(player.getUUID()) != player) {
			return;
		}

		if (!canEdit(player)) {
			Miner.LOGGER.warn("Player {} attempted to modify the Miner config without permission",
					player.getScoreboardName());
			sendResult(player, false, ERROR_NO_PERMISSION, "");
			return;
		}

		MinerConfig config;
		try {
			config = MinerConfigCodec.fromJson(configJson);
		} catch (RuntimeException e) {
			Miner.LOGGER.warn("Rejected invalid Miner config from {}: {}",
					player.getScoreboardName(), e.getMessage());
			sendResult(player, false, ERROR_INVALID_CONFIG, errorMessage(e));
			return;
		}

		ActiveConfig saved;
		try {
			saved = MinerConfigManager.save(config, baseRevision, force);
		} catch (InvalidEntriesException e) {
			if (!e.invalidWhitelistEntries().isEmpty() && !e.invalidExcludedEntries().isEmpty()) {
				sendResult(
						player,
						false,
						ERROR_INVALID_CONFIG,
						"whitelist: " + invalidEntries(e.invalidWhitelistEntries())
								+ "; excluded: " + invalidEntries(e.invalidExcludedEntries()));
			} else if (!e.invalidWhitelistEntries().isEmpty()) {
				sendResult(player, false, ERROR_INVALID_WHITELIST, invalidEntries(e.invalidWhitelistEntries()));
			} else {
				sendResult(player, false, ERROR_INVALID_EXCLUDED, invalidEntries(e.invalidExcludedEntries()));
			}
			return;
		} catch (ConfigConflictException e) {
			Miner.LOGGER.info("Miner config save conflict for {}", player.getScoreboardName());
			sendResult(
					player,
					false,
					ERROR_CONFLICT,
					"",
					e.latestRevision(),
					true,
					MinerConfigCodec.toJson(e.latestConfig()));
			return;
		} catch (IOException e) {
			Miner.LOGGER.error("Failed to write Miner config", e);
			sendResult(player, false, ERROR_IO, errorMessage(e));
			return;
		} catch (RuntimeException e) {
			Miner.LOGGER.warn("Rejected invalid Miner config from {}: {}",
					player.getScoreboardName(), e.getMessage());
			sendResult(player, false, ERROR_INVALID_CONFIG, errorMessage(e));
			return;
		}

		Miner.LOGGER.info("Miner config saved by {}", player.getScoreboardName());
		sendResult(player, true, MESSAGE_SAVED, "", saved.revision(), false, "");
	}

	/**
	 * Changes are allowed for operators (permission level 2). The host of an
	 * unpublished integrated server is also allowed; once a world is opened to
	 * LAN or runs as a dedicated server, only operators can save.
	 */
	public static boolean canEdit(ServerPlayer player) {
		if (player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
			return true;
		}
		MinecraftServer server = player.level().getServer();
		if (server == null || server.isDedicatedServer() || server.isPublished()) {
			return false;
		}
		GameProfile host = server.getSingleplayerProfile();
		return host != null && host.id().equals(player.getUUID());
	}

	private static void sendResult(ServerPlayer player, boolean success, String messageKey, String detail) {
		ActiveConfig current = MinerConfigManager.active();
		sendResult(
				player,
				success,
				messageKey,
				detail,
				current == null ? 0L : current.revision(),
				false,
				"");
	}

	private static void sendResult(
			ServerPlayer player,
			boolean success,
			String messageKey,
			String detail,
			long revision,
			boolean conflict,
			String latestConfigJson) {
		ServerPlayNetworking.send(player, new ConfigSaveResultPayload(
				success,
				messageKey,
				detail == null ? "" : detail,
				revision,
				conflict,
				latestConfigJson == null ? "" : latestConfigJson));
	}

	private static String invalidEntries(List<String> invalidEntries) {
		return invalidEntries.size() <= 5
				? String.join(", ", invalidEntries)
				: String.join(", ", invalidEntries.subList(0, 5)) + " (+" + (invalidEntries.size() - 5) + ")";
	}

	private static String errorMessage(Throwable error) {
		return error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName();
	}
}
