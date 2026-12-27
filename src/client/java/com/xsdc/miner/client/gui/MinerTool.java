package com.xsdc.miner.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Supported vanilla tool categories. The representative stack is used only to
 * discover which blocks can be chain-mined by that tool type; the actual chain
 * logic still checks the player's real tool tier.
 */
@Environment(EnvType.CLIENT)
enum MinerTool {
	PICKAXE("gui.miner.tool.pickaxe", Items.NETHERITE_PICKAXE),
	AXE("gui.miner.tool.axe", Items.NETHERITE_AXE),
	SHOVEL("gui.miner.tool.shovel", Items.NETHERITE_SHOVEL),
	HOE("gui.miner.tool.hoe", Items.NETHERITE_HOE),
	SHEARS("gui.miner.tool.shears", Items.SHEARS);

	private final String translationKey;
	private final Item representativeItem;

	MinerTool(String translationKey, Item representativeItem) {
		this.translationKey = translationKey;
		this.representativeItem = representativeItem;
	}

	Component label() {
		return Component.translatable(this.translationKey);
	}

	ItemStack representativeStack() {
		return new ItemStack(this.representativeItem);
	}
}
