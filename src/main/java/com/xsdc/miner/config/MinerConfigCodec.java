package com.xsdc.miner.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.xsdc.miner.Miner;

import net.minecraft.world.level.GameType;

/**
 * JSON serialization and validation for {@link MinerConfig}. Shared by the
 * server configuration file and the client/server configuration screen.
 */
public final class MinerConfigCodec {
	private static final Gson GSON = new GsonBuilder()
			.setPrettyPrinting()
			.disableHtmlEscaping()
			.create();

	private MinerConfigCodec() {
	}

	public static String toJson(MinerConfig config) {
		return GSON.toJson(toDto(config));
	}

	public static MinerConfig fromJson(String json) {
		ConfigDto dto = GSON.fromJson(json, ConfigDto.class);
		if (dto == null) {
			throw new IllegalArgumentException("config JSON is empty");
		}

		int configVersion = dto.configVersion == null ? MinerConfig.CURRENT_VERSION : dto.configVersion;
		if (configVersion < 1) {
			throw new IllegalArgumentException("configVersion must be >= 1");
		}

		boolean enabled = dto.enabled == null || dto.enabled;
		List<String> whitelist = dto.whitelist == null ? MinerConfig.DEFAULT_WHITELIST : dto.whitelist;
		if (whitelist.stream().anyMatch(Objects::isNull)) {
			throw new IllegalArgumentException("whitelist must not contain null entries");
		}
		List<String> excludedBlocks = dto.excludedBlocks == null
				? MinerConfig.DEFAULT_EXCLUDED_BLOCKS
				: dto.excludedBlocks;
		if (excludedBlocks.stream().anyMatch(Objects::isNull)) {
			throw new IllegalArgumentException("excludedBlocks must not contain null entries");
		}

		Map<GameType, ModeSettings> modes = parseModes(dto.modes);
		return new MinerConfig(
				configVersion,
				enabled,
				Collections.unmodifiableMap(modes),
				List.copyOf(whitelist),
				List.copyOf(excludedBlocks));
	}

	private static Map<GameType, ModeSettings> parseModes(Map<String, ModeDto> dtoModes) {
		if (dtoModes != null) {
			for (String key : dtoModes.keySet()) {
				if (key == null || modeByName(key) == null) {
					Miner.LOGGER.warn("Ignoring unknown game mode '{}' in config", key);
				}
			}
		}

		Map<GameType, ModeSettings> modes = new EnumMap<>(GameType.class);
		for (GameType type : MinerConfig.MODE_ORDER) {
			ModeDto dto = findModeDto(dtoModes, type);
			ModeSettings defaults = MinerConfig.defaultMode(type);
			boolean modeEnabled = dto == null || dto.enabled == null ? defaults.enabled() : dto.enabled;
			int maxBlocks = dto == null || dto.maxBlocks == null ? defaults.maxBlocks() : dto.maxBlocks;
			if (maxBlocks < 0) {
				throw new IllegalArgumentException(
						"modes." + type.name().toLowerCase(Locale.ROOT) + ".maxBlocks must be >= 0");
			}
			modes.put(type, new ModeSettings(modeEnabled, maxBlocks));
		}
		return modes;
	}

	private static ModeDto findModeDto(Map<String, ModeDto> dtoModes, GameType type) {
		if (dtoModes == null) {
			return null;
		}
		for (Map.Entry<String, ModeDto> entry : dtoModes.entrySet()) {
			if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(type.name())) {
				return entry.getValue();
			}
		}
		return null;
	}

	private static GameType modeByName(String name) {
		for (GameType type : MinerConfig.MODE_ORDER) {
			if (type.name().equalsIgnoreCase(name)) {
				return type;
			}
		}
		return null;
	}

	private static ConfigDto toDto(MinerConfig config) {
		ConfigDto dto = new ConfigDto();
		dto.configVersion = config.configVersion();
		dto.enabled = config.enabled();

		Map<String, ModeDto> modes = new LinkedHashMap<>();
		for (GameType type : MinerConfig.MODE_ORDER) {
			ModeSettings settings = config.mode(type);
			ModeDto modeDto = new ModeDto();
			modeDto.enabled = settings.enabled();
			modeDto.maxBlocks = settings.maxBlocks();
			modes.put(type.name().toLowerCase(Locale.ROOT), modeDto);
		}
		dto.modes = modes;
		dto.whitelist = new ArrayList<>(config.whitelist());
		dto.excludedBlocks = new ArrayList<>(config.excludedBlocks());
		return dto;
	}

	private static final class ConfigDto {
		Integer configVersion;
		Boolean enabled;
		Map<String, ModeDto> modes;
		List<String> whitelist;
		List<String> excludedBlocks;
	}

	private static final class ModeDto {
		Boolean enabled;
		Integer maxBlocks;
	}
}
