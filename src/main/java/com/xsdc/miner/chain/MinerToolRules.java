package com.xsdc.miner.chain;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Shared tool-effectiveness checks used by server chain mining and by the
 * client-side block browser.
 */
public final class MinerToolRules {
	private MinerToolRules() {
	}

	public static boolean canHarvest(ItemStack tool, BlockState state) {
		if (tool.isEmpty()) {
			return false;
		}
		// The tool must be the effective tool for this block, not merely a tool
		// that happens to share the whitelist tag.
		if (tool.getDestroySpeed(state) <= 1.0F) {
			return false;
		}
		return !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
	}
}
