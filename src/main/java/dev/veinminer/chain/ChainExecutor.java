package dev.veinminer.chain;

import dev.veinminer.VeinMiner;
import dev.veinminer.config.VeinMinerConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 单个方块的破坏执行：<b>复用服务端原版「玩家挖掘方块」的完整代码路径</b>。
 *
 * <p>为什么直接调用 {@code ServerPlayerGameMode#tryBreakBlock}：
 * 手写掉落复制逻辑必然漏掉细节，而原版方法一次性正确处理了掉落物、经验、工具损耗、
 * 饥饿消耗、统计进度、附魔（时运/精准采集/耐久）等全部行为（PROMPT.md 第四节）。</p>
 *
 * <p>在此基础上补两件原版没有的事（对应需求 7）：</p>
 * <ul>
 *   <li>掉落物自动尝试放入玩家背包，放不下的保留在原位置正常掉出；</li>
 *   <li>矿物经验直接给予玩家，不留下经验球实体。</li>
 * </ul>
 */
public final class ChainExecutor {

    private ChainExecutor() {
    }

    /**
     * 破坏一个方块。
     *
     * @return 是否确实发生了破坏（工具等级不足等原版拒绝的情况返回 false）
     */
    public static boolean breakBlock(ServerPlayer player, BlockPos pos, VeinMinerConfig config) {
        ServerLevel world = (ServerLevel) player.level();

        // 方块可能在扫描后、破坏前被其它因素移除（爆炸、其它玩家、流体等）
        if (world.getBlockState(pos).isAir()) {
            return false;
        }

        // 实体查询有开销：autoPickup 关闭时不必为掉落物做前后快照
        AABB box = new AABB(pos).inflate(1.5D);
        Set<UUID> itemsBefore = config.autoPickup ? idsOf(world, box, ItemEntity.class) : Set.of();
        Set<UUID> orbsBefore = idsOf(world, box, ExperienceOrb.class);

        boolean broken;
        ChainGuard.begin();
        try {
            // 原版完整破坏流程：掉落、经验、耐久、饥饿、统计、附魔全部走原版
            broken = player.gameMode.destroyBlock(pos);
        } catch (RuntimeException e) {
            // 单个方块出错不应中断整个队列
            VeinMiner.LOGGER.error("[VeinMiner] 连锁破坏方块失败: {}", pos, e);
            broken = false;
        } finally {
            ChainGuard.end(); // 守卫必须在 finally 中清除
        }

        if (!broken) {
            return false;
        }

        if (config.autoPickup) {
            collectDrops(player, world, box, itemsBefore);
        }
        absorbExperience(player, world, box, orbsBefore);

        return true;
    }

    /** 把本次破坏新生成的掉落物放进玩家背包；放不下的留在原位置（即原版掉出行为）。 */
    private static void collectDrops(ServerPlayer player, ServerLevel world, AABB box, Set<UUID> before) {
        for (ItemEntity item : world.getEntitiesOfClass(ItemEntity.class, box, entity -> !before.contains(entity.getUUID()))) {
            ItemStack stack = item.getItem();
            if (stack.isEmpty()) {
                item.discard();
                continue;
            }
            // insertStack 会直接修改传入的 stack（放入多少扣多少）
            player.getInventory().add(stack);
            if (stack.isEmpty()) {
                item.discard();
            } else {
                // 背包放不下：剩余部分留在原地正常掉出
                item.setItem(stack);
            }
        }
    }

    /** 经验直接给予玩家，不生成经验球（需求 7）。原版为矿物生成的经验球在此被吸收并移除。 */
    private static void absorbExperience(ServerPlayer player, ServerLevel world, AABB box, Set<UUID> before) {
        for (ExperienceOrb orb : world.getEntitiesOfClass(ExperienceOrb.class, box, entity -> !before.contains(entity.getUUID()))) {
            player.giveExperiencePoints(orb.getValue());
            orb.discard();
        }
    }

    private static <T extends Entity> Set<UUID> idsOf(ServerLevel world, AABB box, Class<T> type) {
        Set<UUID> ids = new HashSet<>();
        for (T entity : world.getEntitiesOfClass(type, box, e -> true)) {
            ids.add(entity.getUUID());
        }
        return ids;
    }
}
