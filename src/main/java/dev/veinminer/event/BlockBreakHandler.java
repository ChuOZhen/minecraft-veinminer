package dev.veinminer.event;

import dev.veinminer.chain.ChainGuard;
import dev.veinminer.chain.ChainQueue;
import dev.veinminer.config.ConfigManager;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;

/**
 * 连锁触发点：监听 {@link PlayerBlockBreakEvents#AFTER}。
 *
 * <p>为什么用 AFTER 而不是 BEFORE：AFTER 在方块已被原版流程成功破坏后回调，
 * 此时起始方块已经完成掉落/经验/耐久/统计结算，连锁只需要处理「它周围还有哪些同类方块」，
 * 语义更简单也更安全（不会出现「起始方块破坏失败但连锁已启动」的情况）。</p>
 *
 * <p>防递归：连锁破坏同样走原版流程，会再次触发本事件，因此第一行就检查
 * {@link ChainGuard#isChaining()}，命中则直接返回，绝不启动新连锁。</p>
 */
public final class BlockBreakHandler {

    private BlockBreakHandler() {
    }

    public static void register() {
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            // 只处理逻辑服务端（单人游戏的内置服务端同样走到这里）
            if (!(world instanceof ServerLevel serverWorld)) {
                return;
            }
            if (!(player instanceof ServerPlayer serverPlayer)) {
                return;
            }
            // ---- 防递归守卫：连锁引发的破坏不再触发扫描 ----
            if (ChainGuard.isChaining()) {
                return;
            }
            // 热键未按住 -> 不连锁（松开后已入队的连锁仍会继续执行完毕）
            if (!ChainQueue.isKeyHeld(serverPlayer)) {
                return;
            }
            // 工具白名单：主手物品不在白名单内时不触发连锁（列表为空表示不限制）
            if (!ConfigManager.getFor(serverPlayer).isToolAllowed(serverPlayer.getMainHandItem())) {
                return;
            }
            ChainQueue.startChain(serverPlayer, serverWorld, pos, state);
        });
    }
}
