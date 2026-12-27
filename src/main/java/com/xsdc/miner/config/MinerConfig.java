package com.xsdc.miner.config;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import net.minecraft.world.level.GameType;

/**
 * Immutable Miner configuration values.
 *
 * <p>The mutable JSON representation and file handling live in
 * {@link MinerConfigManager}.</p>
 */
public record MinerConfig(
		int configVersion,
		boolean enabled,
		Map<GameType, ModeSettings> modes,
		List<String> whitelist,
		List<String> excludedBlocks) {

	public static final int CURRENT_VERSION = 1;

	/**
	 * Default whitelist tags, verified against the block tags shipped with
	 * Minecraft 26.4.1.
	 */
	public static final List<String> DEFAULT_WHITELIST = List.of(
			"#minecraft:mineable/pickaxe",
			"#minecraft:mineable/axe",
			"#minecraft:mineable/shovel",
			"#minecraft:mineable/hoe",
			"#minecraft:shears_extreme_breaking_speed",
			"#minecraft:shears_major_breaking_speed",
			"#minecraft:shears_minor_breaking_speed",
			"minecraft:cobweb");

	/**
	 * Blocks explicitly removed from the effective whitelist. This list is
	 * empty by default and only accepts individual vanilla block IDs.
	 */
	public static final List<String> DEFAULT_EXCLUDED_BLOCKS = List.of();

	/** Stable display/config order for game modes. */
	public static final List<GameType> MODE_ORDER = List.of(
			GameType.SURVIVAL,
			GameType.CREATIVE,
			GameType.ADVENTURE,
			GameType.SPECTATOR);

	public static MinerConfig defaults() {
		EnumMap<GameType, ModeSettings> defaultModes = new EnumMap<>(GameType.class);
		for (GameType type : MODE_ORDER) {
			defaultModes.put(type, defaultMode(type));
		}
		return new MinerConfig(
				CURRENT_VERSION,
				true,
				Collections.unmodifiableMap(defaultModes),
				DEFAULT_WHITELIST,
				DEFAULT_EXCLUDED_BLOCKS);
	}

	public static ModeSettings defaultMode(GameType type) {
		if (type == GameType.SPECTATOR) {
			return new ModeSettings(false, 0);
		}
		return new ModeSettings(true, 0);
	}

	public ModeSettings mode(GameType type) {
		ModeSettings settings = modes.get(type);
		return settings != null ? settings : new ModeSettings(false, 0);
	}
}
