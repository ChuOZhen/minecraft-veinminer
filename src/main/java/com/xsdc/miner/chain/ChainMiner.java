package com.xsdc.miner.chain;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.xsdc.miner.Miner;
import com.xsdc.miner.config.MinerConfigManager;
import com.xsdc.miner.config.MinerConfigManager.ActiveConfig;
import com.xsdc.miner.config.ModeSettings;
import com.xsdc.miner.config.WhitelistRules;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Server-side chain-mining logic.
 */
public final class ChainMiner {
	private static final int[][] NEIGHBOR_OFFSETS = createNeighborOffsets();

	/**
	 * Ore-family tags. The aggregate {@code #minecraft:ores} tag must not be
	 * used because it mixes different ore types. Nether gold ore needs special
	 * handling because it is part of {@code #minecraft:gold_ores} in vanilla
	 * 26.4.1 but must stay in its own group.
	 */
	private static final List<TagKey<Block>> ORE_GROUP_TAGS = List.of(
			tag("coal_ores"),
			tag("copper_ores"),
			tag("diamond_ores"),
			tag("emerald_ores"),
			tag("gold_ores"),
			tag("iron_ores"),
			tag("lapis_ores"),
			tag("redstone_ores"));

	private static final ThreadLocal<Boolean> CHAINING = ThreadLocal.withInitial(() -> false);
	private static final ArrayDeque<PendingChain> PENDING = new ArrayDeque<>();

	private ChainMiner() {
	}

	private record PendingChain(
			ServerLevel level,
			ServerPlayer player,
			BlockPos origin,
			BlockState seedState,
			Item toolItem) {
	}

	/**
	 * Called from Fabric's block-break event. The event fires before the first
	 * block's durability and drops are fully settled, so the chain itself is
	 * queued for the end of the current server tick.
	 */
	public static void onBlockBroken(
			Level level,
			Player player,
			BlockPos pos,
			BlockState state,
			BlockEntity blockEntity) {
		if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
			return;
		}
		if (CHAINING.get()) {
			return;
		}

		ActiveConfig active = MinerConfigManager.active();
		if (active == null || !active.enabled()) {
			return;
		}
		ModeSettings settings = active.mode(serverPlayer.gameMode());
		if (!settings.enabled() || settings.maxBlocks() == 1) {
			return;
		}
		if (!ChainKeyState.isHolding(serverPlayer.getUUID())) {
			return;
		}

		ItemStack tool = serverPlayer.getMainHandItem();
		if (!isAllowedTool(tool)) {
			return;
		}
		if (!isEligibleBlock(state, active.whitelist(), serverLevel, pos)) {
			return;
		}
		if (!MinerToolRules.canHarvest(tool, state)) {
			return;
		}

		PENDING.addLast(new PendingChain(
				serverLevel,
				serverPlayer,
				pos.immutable(),
				state,
				tool.getItem()));
	}

	/**
	 * Runs queued chains at the end of a server tick, after the first block's
	 * normal break processing has finished.
	 */
	public static void tick(MinecraftServer server) {
		if (PENDING.isEmpty()) {
			return;
		}

		List<PendingChain> batch = new ArrayList<>(PENDING);
		PENDING.clear();
		for (PendingChain pending : batch) {
			try {
				process(pending);
			} catch (RuntimeException e) {
				Miner.LOGGER.error(
						"Failed to process chain mining task for " + pending.player().getScoreboardName(),
						e);
			}
		}
	}

	public static void clearPending() {
		PENDING.clear();
	}

	private static void process(PendingChain pending) {
		if (CHAINING.get()) {
			return;
		}

		ServerLevel level = pending.level();
		ServerPlayer player = pending.player();
		if (player.isRemoved() || !player.isAlive()) {
			return;
		}
		if (player.level() != level) {
			return;
		}
		MinecraftServer server = level.getServer();
		if (server.getPlayerList().getPlayer(player.getUUID()) != player) {
			return;
		}

		ActiveConfig active = MinerConfigManager.active();
		if (active == null || !active.enabled()) {
			return;
		}
		ModeSettings settings = active.mode(player.gameMode());
		if (!settings.enabled()) {
			return;
		}
		int maxBlocks = settings.maxBlocks();
		if (maxBlocks == 1) {
			return;
		}

		ItemStack tool = player.getMainHandItem();
		if (tool.isEmpty() || tool.getItem() != pending.toolItem() || !isAllowedTool(tool)) {
			return;
		}

		BlockState seedState = pending.seedState();
		WhitelistRules whitelist = active.whitelist();
		BlockPos origin = pending.origin();
		if (!isEligibleBlock(seedState, whitelist, level, origin)) {
			return;
		}
		if (!MinerToolRules.canHarvest(tool, seedState)) {
			return;
		}

		Block seedBlock = seedState.getBlock();
		Set<TagKey<Block>> seedOreTags = oreGroupTags(seedState);
		Set<BlockPos> visited = new HashSet<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		visited.add(origin);
		enqueueNeighbors(origin, visited, queue);

		// The first block is already broken and counts toward maxBlocks.
		int broken = 1;
		CHAINING.set(true);
		try {
			while (!queue.isEmpty()) {
				if (maxBlocks > 0 && broken >= maxBlocks) {
					break;
				}

				BlockPos pos = queue.pollFirst();
				if (!level.isInWorldBounds(pos) || !level.isLoaded(pos)) {
					continue;
				}

				BlockState state = level.getBlockState(pos);
				if (!sameGroup(seedBlock, seedOreTags, state)) {
					continue;
				}
				if (!isEligibleBlock(state, whitelist, level, pos)) {
					continue;
				}

				ItemStack currentTool = player.getMainHandItem();
				if (currentTool.isEmpty() || currentTool.getItem() != pending.toolItem()) {
					break;
				}
				if (!MinerToolRules.canHarvest(currentTool, state)) {
					continue;
				}
				if (!level.mayInteract(player, pos)) {
					continue;
				}
				if (server.isUnderSpawnProtection(level, pos, player)) {
					continue;
				}

				// Vanilla player-break logic handles drops, enchantments, XP,
				// durability, block updates and block entities.
				if (!player.gameMode.destroyBlock(pos)) {
					continue;
				}
				broken++;

				if (player.getMainHandItem().isEmpty()) {
					break;
				}
				if (maxBlocks > 0 && broken >= maxBlocks) {
					break;
				}
				enqueueNeighbors(pos, visited, queue);
			}
		} finally {
			CHAINING.set(false);
		}
	}

	private static boolean isEligibleBlock(
			BlockState state,
			WhitelistRules whitelist,
			ServerLevel level,
			BlockPos pos) {
		if (state.isAir()) {
			return false;
		}
		Block block = state.getBlock();
		Identifier id = BuiltInRegistries.BLOCK.getKey(block);
		if (id == null || !"minecraft".equals(id.getNamespace())) {
			return false;
		}
		if (!whitelist.matches(state)) {
			return false;
		}
		// Unbreakable blocks have a negative destroy speed.
		return state.getDestroySpeed(level, pos) >= 0.0F;
	}

	private static boolean isAllowedTool(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		Item item = stack.getItem();
		Identifier id = BuiltInRegistries.ITEM.getKey(item);
		if (id == null || !"minecraft".equals(id.getNamespace())) {
			return false;
		}
		if (item == Items.SHEARS) {
			return true;
		}
		return stack.is(holder -> holder.is(ItemTags.PICKAXES)
				|| holder.is(ItemTags.AXES)
				|| holder.is(ItemTags.SHOVELS)
				|| holder.is(ItemTags.HOES));
	}

	private static Set<TagKey<Block>> oreGroupTags(BlockState state) {
		if (state.getBlock() == Blocks.NETHER_GOLD_ORE) {
			return Set.of();
		}
		Set<TagKey<Block>> groups = null;
		for (TagKey<Block> tag : ORE_GROUP_TAGS) {
			if (state.is(tag)) {
				if (groups == null) {
					groups = new HashSet<>();
				}
				groups.add(tag);
			}
		}
		return groups == null ? Set.of() : groups;
	}

	private static boolean sameGroup(
			Block seedBlock,
			Set<TagKey<Block>> seedOreTags,
			BlockState candidate) {
		if (candidate.getBlock() == seedBlock) {
			return true;
		}
		if (seedOreTags.isEmpty() || candidate.getBlock() == Blocks.NETHER_GOLD_ORE) {
			return false;
		}
		for (TagKey<Block> tag : seedOreTags) {
			if (candidate.is(tag)) {
				return true;
			}
		}
		return false;
	}

	private static void enqueueNeighbors(
			BlockPos pos,
			Set<BlockPos> visited,
			ArrayDeque<BlockPos> queue) {
		for (int[] offset : NEIGHBOR_OFFSETS) {
			BlockPos neighbor = pos.offset(offset[0], offset[1], offset[2]);
			if (visited.add(neighbor)) {
				queue.addLast(neighbor);
			}
		}
	}

	private static int[][] createNeighborOffsets() {
		int[][] offsets = new int[26][3];
		int index = 0;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = -1; dy <= 1; dy++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (dx == 0 && dy == 0 && dz == 0) {
						continue;
					}
					offsets[index][0] = dx;
					offsets[index][1] = dy;
					offsets[index][2] = dz;
					index++;
				}
			}
		}
		return offsets;
	}

	private static TagKey<Block> tag(String path) {
		return TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("minecraft", path));
	}
}
