package dev.veinminer.chain;

import dev.veinminer.VeinMiner;
import dev.veinminer.config.ConfigManager;
import dev.veinminer.config.VeinMinerConfig;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 逐玩家连锁队列：把 BFS 结果分批消费，<b>每个游戏刻最多破坏 N 个方块</b>。
 *
 * <p>关键约束（PROMPT.md 第二节 6 / 8）：</p>
 * <ul>
 *   <li>禁止在同一时刻瞬间破坏全部方块 —— 由 {@code blocksPerTick} 限流；</li>
 *   <li>松开热键不会中断已入队的连锁，只是不再开始新的连锁；</li>
 *   <li>终止条件：工具耐久耗尽 / 饥饿为 0 / 达到数量上限 / 队列清空。</li>
 * </ul>
 *
 * <p>所有方法都只在服务端主线程调用（Fabric 事件与 tick 回调保证）。</p>
 */
public final class ChainQueue {

    private static final Map<UUID, PlayerChainState> STATES = new HashMap<>();

    private ChainQueue() {
    }

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTING.register(ServerHolder::set);
        ServerTickEvents.END_SERVER_TICK.register(server -> tick());

        // 玩家离线：立即清理其队列，避免为离线玩家继续破坏世界
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID uuid = handler.getPlayer().getUUID();
            STATES.remove(uuid);
            ConfigManager.clearPlayerConfig(uuid);
        });

        // 关服：清空队列、重置守卫与服务端引用
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            STATES.clear();
            ChainGuard.reset();
            ServerHolder.set(null);
        });
    }

    private static PlayerChainState stateOf(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), PlayerChainState::new);
    }

    /** 客户端同步「热键按住/松开」状态。 */
    public static void setKeyHeld(ServerPlayer player, boolean held) {
        PlayerChainState state = stateOf(player);
        if (state.isKeyHeld() == held) {
            return;
        }
        state.setKeyHeld(held);
        if (held) {
            state.resetChainCounter();
        }
    }

    /** 该玩家当前待破坏的队列长度（自测与调试用）。 */
    public static int pendingCount(ServerPlayer player) {
        PlayerChainState state = STATES.get(player.getUUID());
        return state == null ? 0 : state.queue().size();
    }

    public static boolean isKeyHeld(ServerPlayer player) {
        PlayerChainState state = STATES.get(player.getUUID());
        return state != null && state.isKeyHeld();
    }

    /**
     * 触发点：玩家用原版流程破坏了一个方块，且热键处于按住状态。
     * 这里只做扫描与入队，真正的破坏交给 {@link #tick()} 分批执行。
     */
    public static void startChain(ServerPlayer player, ServerLevel world, BlockPos origin, BlockState originState) {
        VeinMinerConfig config = ConfigManager.getFor(player);
        PlayerChainState state = stateOf(player);

        List<BlockPos> targets = ChainScanner.collect(world, origin, originState, player, config);
        if (targets.isEmpty()) {
            return;
        }

        // 若该玩家上一次连锁尚未结束，先清空旧队列（新连锁优先）
        state.clear();
        state.resetChainCounter();
        state.queue().addAll(targets);

        if (config.actionBarFeedback) {
            player.sendSystemMessage(
                    Component.translatable("veinminer.message.chain_started", targets.size()),
                    true // overlay = 动作栏
            );
        }
        VeinMiner.LOGGER.debug("[VeinMiner] {} 触发连锁：{} 个方块", player.getName().getString(), targets.size());
    }

    /** 服务端每个游戏刻推进所有玩家的队列。 */
    private static void tick() {
        if (STATES.isEmpty()) {
            return;
        }
        for (PlayerChainState state : STATES.values()) {
            if (state.isEmpty()) {
                continue;
            }
            ServerPlayer player = findPlayer(state.playerId());
            if (player == null) {
                state.clear();
                continue;
            }
            // 单个玩家的配置可能被其客户端更新，因此每刻按玩家取一次
            VeinMinerConfig config = ConfigManager.getFor(player);
            if (!canContinue(player, state, config)) {
                state.clear();
                continue;
            }

            int budget = config.blocksPerTick;
            while (budget-- > 0 && !state.isEmpty()) {
                BlockPos pos = state.queue().poll();
                if (pos == null) {
                    break;
                }
                boolean broken = ChainExecutor.breakBlock(player, pos, config);
                if (broken) {
                    state.countDestroyed();
                }
                // 每个方块破坏后都要重新检查终止条件
                if (!canContinue(player, state, config)) {
                    state.clear();
                    break;
                }
            }
        }
    }

    /**
     * 终止条件检查（PROMPT.md 第二节 8）：
     * 工具耐久耗尽 / 饥饿为 0 / 达到数量上限。
     */
    private static boolean canContinue(ServerPlayer player, PlayerChainState state, VeinMinerConfig config) {
        if (state.isEmpty()) {
            return false;
        }
        if (config.maxBlocks > 0 && state.destroyed() >= config.maxBlocks) {
            return false;
        }
        if (!hasUsableTool(player)) {
            return false;
        }
        FoodData hunger = player.getFoodData();
        if (hunger.getFoodLevel() <= 0) {
            return false;
        }
        return true;
    }

    /** 工具耐久是否还能支撑一次破坏。 */
    private static boolean hasUsableTool(ServerPlayer player) {
        ItemStack tool = player.getMainHandItem();
        if (tool.isEmpty()) {
            return false;
        }
        if (!tool.isDamageableItem()) {
            return true; // 无耐久概念的物品（例如创造模式常用道具）
        }
        return tool.getMaxDamage() - tool.getDamageValue() > 0;
    }

    private static ServerPlayer findPlayer(UUID uuid) {
        MinecraftServer server = ServerHolder.server();
        return server == null ? null : server.getPlayerList().getPlayer(uuid);
    }
}
