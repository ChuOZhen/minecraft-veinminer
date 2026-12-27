package com.xsdc.miner.config;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.xsdc.miner.Miner;

import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Compiled block whitelist. Entries starting with {@code #} are block tags;
 * other entries are individual vanilla block IDs. A separate list of excluded
 * blocks subtracts specific vanilla blocks from the effective whitelist.
 */
public final class WhitelistRules {
	private final Set<TagKey<Block>> tags;
	private final Set<Block> blocks;
	private final Set<Block> excludedBlocks;
	private final List<String> invalidEntries;
	private final List<String> invalidExcludedEntries;

	private WhitelistRules(
			Set<TagKey<Block>> tags,
			Set<Block> blocks,
			Set<Block> excludedBlocks,
			List<String> invalidEntries,
			List<String> invalidExcludedEntries) {
		this.tags = tags;
		this.blocks = blocks;
		this.excludedBlocks = excludedBlocks;
		this.invalidEntries = invalidEntries;
		this.invalidExcludedEntries = invalidExcludedEntries;
	}

	public static WhitelistRules compile(List<String> entries) {
		return compile(entries, List.of(), true);
	}

	public static WhitelistRules compile(List<String> entries, List<String> excludedEntries) {
		return compile(entries, excludedEntries, true);
	}

	/**
	 * Compiles the whitelist and excluded block lists. {@code logWarnings} can
	 * be disabled for live GUI validation so typing does not spam the log.
	 */
	public static WhitelistRules compile(
			List<String> entries,
			List<String> excludedEntries,
			boolean logWarnings) {
		Objects.requireNonNull(entries, "entries");
		Objects.requireNonNull(excludedEntries, "excludedEntries");
		Set<TagKey<Block>> tags = new LinkedHashSet<>();
		Set<Block> blocks = new LinkedHashSet<>();
		Set<Block> excludedBlocks = new LinkedHashSet<>();
		List<String> invalidEntries = new ArrayList<>();
		List<String> invalidExcludedEntries = new ArrayList<>();
		Set<Identifier> loadedTags = loadedBlockTagIds();
		boolean canValidateTags = !loadedTags.isEmpty();

		for (String rawEntry : entries) {
			if (rawEntry == null) {
				if (logWarnings) {
					Miner.LOGGER.warn("Ignoring null whitelist entry");
				}
				invalidEntries.add("null");
				continue;
			}

			String entry = rawEntry.trim();
			if (entry.isEmpty()) {
				if (logWarnings) {
					Miner.LOGGER.warn("Ignoring empty whitelist entry");
				}
				invalidEntries.add(rawEntry);
				continue;
			}

			if (entry.charAt(0) == '#') {
				Identifier id = Identifier.tryParse(entry.substring(1));
				if (id == null) {
					if (logWarnings) {
						Miner.LOGGER.warn("Ignoring invalid block tag '{}' in whitelist", rawEntry);
					}
					invalidEntries.add(rawEntry);
					continue;
				}
				if (canValidateTags && !loadedTags.contains(id)) {
					if (logWarnings) {
						Miner.LOGGER.warn("Ignoring unknown block tag '{}' in whitelist", rawEntry);
					}
					invalidEntries.add(rawEntry);
					continue;
				}
				tags.add(TagKey.create(Registries.BLOCK, id));
			} else {
				Identifier id = Identifier.tryParse(entry);
				if (id == null) {
					if (logWarnings) {
						Miner.LOGGER.warn("Ignoring invalid block ID '{}' in whitelist", rawEntry);
					}
					invalidEntries.add(rawEntry);
					continue;
				}
				if (!"minecraft".equals(id.getNamespace())) {
					if (logWarnings) {
						Miner.LOGGER.warn("Ignoring non-vanilla block '{}' in whitelist", rawEntry);
					}
					invalidEntries.add(rawEntry);
					continue;
				}
				Optional<Block> block = BuiltInRegistries.BLOCK.getOptional(id);
				if (block.isEmpty()) {
					if (logWarnings) {
						Miner.LOGGER.warn("Ignoring unknown vanilla block '{}' in whitelist", rawEntry);
					}
					invalidEntries.add(rawEntry);
					continue;
				}
				blocks.add(block.get());
			}
		}

		for (String rawEntry : excludedEntries) {
			if (rawEntry == null) {
				if (logWarnings) {
					Miner.LOGGER.warn("Ignoring null excluded block entry");
				}
				invalidExcludedEntries.add("null");
				continue;
			}

			String entry = rawEntry.trim();
			if (entry.isEmpty()) {
				if (logWarnings) {
					Miner.LOGGER.warn("Ignoring empty excluded block entry");
				}
				invalidExcludedEntries.add(rawEntry);
				continue;
			}

			if (entry.charAt(0) == '#') {
				if (logWarnings) {
					Miner.LOGGER.warn("Ignoring block tag '{}' in excluded block list", rawEntry);
				}
				invalidExcludedEntries.add(rawEntry);
				continue;
			}

			Identifier id = Identifier.tryParse(entry);
			if (id == null) {
				if (logWarnings) {
					Miner.LOGGER.warn("Ignoring invalid excluded block ID '{}'", rawEntry);
				}
				invalidExcludedEntries.add(rawEntry);
				continue;
			}
			if (!"minecraft".equals(id.getNamespace())) {
				if (logWarnings) {
					Miner.LOGGER.warn("Ignoring non-vanilla excluded block '{}'", rawEntry);
				}
				invalidExcludedEntries.add(rawEntry);
				continue;
			}
			Optional<Block> block = BuiltInRegistries.BLOCK.getOptional(id);
			if (block.isEmpty()) {
				if (logWarnings) {
					Miner.LOGGER.warn("Ignoring unknown vanilla excluded block '{}'", rawEntry);
				}
				invalidExcludedEntries.add(rawEntry);
				continue;
			}
			excludedBlocks.add(block.get());
		}

		return new WhitelistRules(
				Set.copyOf(tags),
				Set.copyOf(blocks),
				Set.copyOf(excludedBlocks),
				List.copyOf(invalidEntries),
				List.copyOf(invalidExcludedEntries));
	}

	private static Set<Identifier> loadedBlockTagIds() {
		try (Stream<HolderSet.Named<Block>> stream = BuiltInRegistries.BLOCK.getTags()) {
			return stream.map(tag -> tag.key().location()).collect(Collectors.toSet());
		}
	}

	public boolean matches(BlockState state) {
		return !isExcluded(state.getBlock()) && matchesWhitelist(state);
	}

	/**
	 * Whether the whitelist itself contains the block, ignoring exclusions.
	 */
	public boolean matchesWhitelist(BlockState state) {
		for (TagKey<Block> tag : tags) {
			if (state.is(tag)) {
				return true;
			}
		}
		for (Block block : blocks) {
			if (state.is(block)) {
				return true;
			}
		}
		return false;
	}

	public boolean isExcluded(Block block) {
		return excludedBlocks.contains(block);
	}

	public int tagCount() {
		return tags.size();
	}

	public int blockCount() {
		return blocks.size();
	}

	public int excludedCount() {
		return excludedBlocks.size();
	}

	public boolean hasInvalidEntries() {
		return !invalidEntries.isEmpty();
	}

	public boolean hasInvalidExcludedEntries() {
		return !invalidExcludedEntries.isEmpty();
	}

	public List<String> invalidEntries() {
		return invalidEntries;
	}

	public List<String> invalidExcludedEntries() {
		return invalidExcludedEntries;
	}
}
