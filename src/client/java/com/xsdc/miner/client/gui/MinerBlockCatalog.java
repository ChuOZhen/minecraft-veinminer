package com.xsdc.miner.client.gui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.xsdc.miner.Miner;
import com.xsdc.miner.chain.MinerToolRules;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Client-side catalog of vanilla blocks grouped by the tool type that can
 * chain-mine them. Displaying the whole compatible set lets the whitelist GUI
 * toggle individual blocks instead of making users edit raw tags.
 */
@Environment(EnvType.CLIENT)
final class MinerBlockCatalog {
	record Entry(
			Block block,
			Identifier id,
			String idText,
			String localizedName,
			String searchText,
			ItemStack icon) {
		boolean hasIcon() {
			return !this.icon.isEmpty();
		}

		boolean matches(List<String> tokens) {
			for (String token : tokens) {
				if (!this.searchText.contains(token)) {
					return false;
				}
			}
			return true;
		}
	}

	private final Map<MinerTool, List<Entry>> byTool;

	MinerBlockCatalog(Minecraft minecraft) {
		Map<MinerTool, List<Entry>> entries = new EnumMap<>(MinerTool.class);
		for (MinerTool tool : MinerTool.values()) {
			entries.put(tool, new ArrayList<>());
		}

		Language english = loadEnglish(minecraft);
		Map<MinerTool, ItemStack> tools = new EnumMap<>(MinerTool.class);
		for (MinerTool tool : MinerTool.values()) {
			tools.put(tool, tool.representativeStack());
		}

		for (Block block : BuiltInRegistries.BLOCK) {
			Identifier id = BuiltInRegistries.BLOCK.getKey(block);
			if (id == null || !"minecraft".equals(id.getNamespace())) {
				continue;
			}

			BlockState state = block.defaultBlockState();
			if (state.isAir()) {
				continue;
			}
			if (minecraft.level != null
					&& state.getDestroySpeed(minecraft.level, BlockPos.ZERO) < 0.0F) {
				continue;
			}

			List<MinerTool> matchingTools = new ArrayList<>();
			for (MinerTool tool : MinerTool.values()) {
				if (MinerToolRules.canHarvest(tools.get(tool), state)) {
					matchingTools.add(tool);
				}
			}
			if (matchingTools.isEmpty()) {
				continue;
			}

			String idText = id.toString();
			String localizedName = block.getName().getString();
			if (localizedName.isBlank()) {
				localizedName = idText;
			}
			String englishName = "";
			if (english != null) {
				String translated = english.getOrDefault(block.getDescriptionId(), "");
				if (!translated.isBlank() && !translated.equals(block.getDescriptionId())) {
					englishName = translated;
				}
			}
			Item item = block.asItem();
			ItemStack icon = item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
			Entry entry = new Entry(
					block,
					id,
					idText,
					localizedName,
					searchText(localizedName, idText, id, block.getDescriptionId(), englishName),
					icon);
			for (MinerTool tool : matchingTools) {
				entries.get(tool).add(entry);
			}
		}

		Map<MinerTool, List<Entry>> frozen = new EnumMap<>(MinerTool.class);
		for (MinerTool tool : MinerTool.values()) {
			frozen.put(tool, List.copyOf(entries.get(tool)));
		}
		this.byTool = Collections.unmodifiableMap(frozen);
	}

	List<Entry> entries(MinerTool tool) {
		return this.byTool.getOrDefault(tool, List.of());
	}

	private static Language loadEnglish(Minecraft minecraft) {
		try {
			return ClientLanguage.loadFrom(minecraft.getResourceManager(), List.of("en_us"), false);
		} catch (RuntimeException e) {
			Miner.LOGGER.warn("Unable to load English names for Miner GUI search; using ID search only", e);
			return null;
		}
	}

	private static String searchText(
			String localizedName,
			String idText,
			Identifier id,
			String descriptionId,
			String englishName) {
		StringBuilder builder = new StringBuilder();
		appendSearchTerm(builder, localizedName);
		appendSearchTerm(builder, englishName);
		appendSearchTerm(builder, idText);
		appendSearchTerm(builder, id.getPath());
		appendSearchTerm(builder, idText.replace(':', ' '));
		appendSearchTerm(builder, id.getPath().replace('_', ' '));
		appendSearchTerm(builder, descriptionId);
		return builder.toString().toLowerCase(Locale.ROOT);
	}

	private static void appendSearchTerm(StringBuilder builder, String term) {
		if (term == null || term.isBlank()) {
			return;
		}
		if (!builder.isEmpty()) {
			builder.append('\n');
		}
		builder.append(term);
	}
}
