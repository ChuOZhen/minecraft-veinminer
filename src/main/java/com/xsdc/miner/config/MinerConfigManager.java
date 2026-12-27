package com.xsdc.miner.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import com.xsdc.miner.Miner;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.GameType;

/**
 * Loads, validates and reloads {@code config/miner.json}.
 */
public final class MinerConfigManager {
	public record ActiveConfig(MinerConfig config, WhitelistRules whitelist, long revision) {
		public boolean enabled() {
			return config.enabled();
		}

		public ModeSettings mode(GameType type) {
			return config.mode(type);
		}
	}

	/**
	 * Thrown when a configuration submitted by the GUI contains whitelist or
	 * excluded-block entries that cannot be resolved.
	 */
	public static final class InvalidEntriesException extends RuntimeException {
		private final List<String> invalidWhitelistEntries;
		private final List<String> invalidExcludedEntries;

		public InvalidEntriesException(List<String> invalidWhitelistEntries, List<String> invalidExcludedEntries) {
			super("Invalid config entries (whitelist: " + String.join(", ", invalidWhitelistEntries)
					+ ", excluded: " + String.join(", ", invalidExcludedEntries) + ")");
			this.invalidWhitelistEntries = List.copyOf(invalidWhitelistEntries);
			this.invalidExcludedEntries = List.copyOf(invalidExcludedEntries);
		}

		public List<String> invalidWhitelistEntries() {
			return invalidWhitelistEntries;
		}

		public List<String> invalidExcludedEntries() {
			return invalidExcludedEntries;
		}
	}

	/**
	 * Thrown when another operator saved or reloaded the config after the GUI
	 * opened the current snapshot.
	 */
	public static final class ConfigConflictException extends RuntimeException {
		private final MinerConfig latestConfig;
		private final long latestRevision;

		public ConfigConflictException(MinerConfig latestConfig, long latestRevision) {
			super("Config changed on server at revision " + latestRevision);
			this.latestConfig = latestConfig;
			this.latestRevision = latestRevision;
		}

		public MinerConfig latestConfig() {
			return latestConfig;
		}

		public long latestRevision() {
			return latestRevision;
		}
	}

	private static final String FILE_NAME = "miner.json";
	private static final AtomicLong REVISIONS = new AtomicLong();
	private static volatile ActiveConfig active;

	private MinerConfigManager() {
	}

	/**
	 * Current active configuration, or {@code null} before the server has
	 * loaded it.
	 */
	public static ActiveConfig active() {
		return active;
	}

	public static void loadForServer() {
		try {
			reload();
		} catch (Exception e) {
			Miner.LOGGER.error("Failed to load Miner config; falling back to built-in defaults", e);
			MinerConfig defaults = MinerConfig.defaults();
			active = new ActiveConfig(
					defaults,
					WhitelistRules.compile(defaults.whitelist(), defaults.excludedBlocks()),
					REVISIONS.incrementAndGet());
		}
	}

	/**
	 * Re-reads the config file. On failure the previously active config is
	 * kept unchanged.
	 */
	public static ActiveConfig reload() throws IOException {
		MinerConfig config = loadOrCreate(configPath());
		ActiveConfig next = new ActiveConfig(
				config,
				WhitelistRules.compile(config.whitelist(), config.excludedBlocks()),
				REVISIONS.incrementAndGet());
		active = next;
		Miner.LOGGER.info("Miner config loaded: enabled={}, block tags={}, block IDs={}, excluded={}",
				next.enabled(),
				next.whitelist().tagCount(),
				next.whitelist().blockCount(),
				next.whitelist().excludedCount());
		return next;
	}

	/**
	 * Validates, saves and activates a configuration submitted through the
	 * configuration screen. Unlike {@link #reload()}, invalid whitelist entries
	 * and excluded blocks are rejected instead of being silently ignored.
	 *
	 * @param expectedRevision revision the GUI started from
	 * @param force            overwrite even if the server revision changed
	 */
	public static ActiveConfig save(MinerConfig config, long expectedRevision, boolean force) throws IOException {
		WhitelistRules rules = WhitelistRules.compile(config.whitelist(), config.excludedBlocks());
		if (rules.hasInvalidEntries() || rules.hasInvalidExcludedEntries()) {
			throw new InvalidEntriesException(rules.invalidEntries(), rules.invalidExcludedEntries());
		}

		ActiveConfig current = active;
		if (!force && current != null && current.revision() != expectedRevision) {
			throw new ConfigConflictException(current.config(), current.revision());
		}

		write(configPath(), config);
		ActiveConfig next = new ActiveConfig(config, rules, REVISIONS.incrementAndGet());
		active = next;
		Miner.LOGGER.info("Miner config saved: enabled={}, block tags={}, block IDs={}, excluded={}",
				next.enabled(),
				next.whitelist().tagCount(),
				next.whitelist().blockCount(),
				next.whitelist().excludedCount());
		return next;
	}

	private static Path configPath() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
	}

	private static MinerConfig loadOrCreate(Path path) throws IOException {
		if (Files.notExists(path)) {
			MinerConfig defaults = MinerConfig.defaults();
			write(path, defaults);
			return defaults;
		}
		return MinerConfigCodec.fromJson(Files.readString(path, StandardCharsets.UTF_8));
	}

	private static void write(Path path, MinerConfig config) throws IOException {
		Path parent = path.getParent();
		if (parent != null) {
			Files.createDirectories(parent);
		}
		String json = MinerConfigCodec.toJson(config) + System.lineSeparator();
		Files.writeString(path, json, StandardCharsets.UTF_8);
	}
}
