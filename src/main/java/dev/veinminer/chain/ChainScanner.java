package dev.veinminer.chain;

import dev.veinminer.config.VeinMinerConfig;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 矿脉连通扫描：从起始方块出发做 BFS，收集可被连锁破坏的方块集合。
 *
 * <p>规则（PROMPT.md 第二节）：</p>
 * <ul>
 *   <li><b>26 方向连通</b>：3×3×3 立方内所有相邻与对角相接的方块都算连通；</li>
 *   <li><b>同 ID 传播</b>：只在与被挖方块相同方块 ID 之间传播
 *       （可选开启「深板岩变体互相连通」，此时同一矿物的石质/深板岩变体视为一组）；</li>
 *   <li>每个候选方块必须同时满足：白名单命中（且未命中黑名单）、当前工具满足原版挖掘等级要求。</li>
 * </ul>
 *
 * <p>去重使用 {@link HashSet}（{@link BlockPos} 的 hashCode/equals 基于坐标，且内部用 long 编码），
 * 复杂度对单次连锁的规模而言完全可接受。</p>
 */
public final class ChainScanner {

    /** 26 方向偏移：{-1,0,1}³ 去掉原点。 */
    private static final int[][] NEIGHBOURS = buildNeighbours();

    private ChainScanner() {
    }

    private static int[][] buildNeighbours() {
        List<int[]> dirs = new ArrayList<>(26);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) {
                        continue;
                    }
                    dirs.add(new int[]{dx, dy, dz});
                }
            }
        }
        return dirs.toArray(new int[0][]);
    }

    /**
     * 收集起始方块周围可连锁破坏的方块。
     *
     * @param world       服务端世界
     * @param origin      起始方块坐标（该方块<b>已被原版流程破坏</b>，不会出现在结果里）
     * @param originState 起始方块被破坏前的状态，用于确定「同 ID」判定基准
     * @param player      触发连锁的玩家，用于读取主手工具与配置
     * @param config      当前生效配置
     * @return 待破坏的坐标集合，按 BFS 由近及远排序；数量不超过 {@code maxBlocks}（0 表示无限制）
     */
    public static List<BlockPos> collect(ServerLevel world,
                                         BlockPos origin,
                                         BlockState originState,
                                         ServerPlayer player,
                                         VeinMinerConfig config) {
        Block targetBlock = originState.getBlock();
        ItemStack tool = player.getMainHandItem();

        List<BlockPos> result = new ArrayList<>();
        Set<BlockPos> visited = new HashSet<>();
        Deque<BlockPos> frontier = new ArrayDeque<>();

        // 起点：先看起始方块自己的 26 邻域
        visited.add(origin);
        frontier.add(origin);

        int limit = config.maxBlocks; // 0 = 无限制

        while (!frontier.isEmpty()) {
            BlockPos current = frontier.poll();
            for (int[] dir : NEIGHBOURS) {
                BlockPos candidate = current.offset(dir[0], dir[1], dir[2]);
                if (!visited.add(candidate)) {
                    continue; // HashSet 去重
                }
                if (!world.isLoaded(candidate)) {
                    continue;
                }
                BlockState state = world.getBlockState(candidate);
                if (state.isAir()) {
                    continue;
                }
                if (!matches(targetBlock, state.getBlock(), config)) {
                    continue;
                }
                if (!config.isAllowed(state.getBlock())) {
                    continue; // 白名单 / 黑名单
                }
                if (!canHarvest(tool, state)) {
                    continue; // 工具等级不足：跳过，不破坏、不掉落、不消耗耐久
                }

                result.add(candidate);
                frontier.add(candidate);

                if (limit > 0 && result.size() >= limit) {
                    return result; // 达到数量上限，截断
                }
            }
        }
        return result;
    }

    /**
     * 与原版一致的挖掘等级判断：
     * 方块声明需要工具时必须由当前工具满足，否则即使能挖也视为「等级不足」。
     *
     * <p>对应原版 {@code ServerPlayerGameMode#tryBreakBlock} 中的
     * {@code state.requiresCorrectToolForDrops() && !stack.isCorrectToolForDrops(state)} 分支。</p>
     */
    public static boolean canHarvest(ItemStack tool, BlockState state) {
        if (tool.isEmpty()) {
            return false;
        }
        if (state.requiresCorrectToolForDrops() && !tool.isCorrectToolForDrops(state)) {
            return false;
        }
        return true;
    }

    /** 传播判定：严格同 ID；开启变体连通时，同一矿物的石质/深板岩变体互为同类。 */
    private static boolean matches(Block target, Block candidate, VeinMinerConfig config) {
        if (target == candidate) {
            return true;
        }
        if (!config.deepslateVariantsConnect) {
            return false;
        }
        return variantGroup(target) == variantGroup(candidate);
    }

    /**
     * 深板岩变体 -> 石质变体 的归一化。
     * 使用方块常量做引用比较（{@code Blocks} 中的对象就是注册表单例），避免字符串开销。
     */
    private static Block variantGroup(Block block) {
        if (block == Blocks.DEEPSLATE_COAL_ORE) return Blocks.COAL_ORE;
        if (block == Blocks.DEEPSLATE_COPPER_ORE) return Blocks.COPPER_ORE;
        if (block == Blocks.DEEPSLATE_IRON_ORE) return Blocks.IRON_ORE;
        if (block == Blocks.DEEPSLATE_GOLD_ORE) return Blocks.GOLD_ORE;
        if (block == Blocks.DEEPSLATE_DIAMOND_ORE) return Blocks.DIAMOND_ORE;
        if (block == Blocks.DEEPSLATE_EMERALD_ORE) return Blocks.EMERALD_ORE;
        if (block == Blocks.DEEPSLATE_REDSTONE_ORE) return Blocks.REDSTONE_ORE;
        if (block == Blocks.DEEPSLATE_LAPIS_ORE) return Blocks.LAPIS_ORE;
        return block;
    }
}
