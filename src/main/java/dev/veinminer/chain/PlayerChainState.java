package dev.veinminer.chain;

import net.minecraft.core.BlockPos;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;

/**
 * 单个玩家的连锁状态：队列按玩家隔离（PROMPT.md 第三节「性能」）。
 */
public final class PlayerChainState {

    private final UUID playerId;

    /** 待破坏方块队列；BFS 结果按由近及远入队。 */
    private final Deque<BlockPos> queue = new ArrayDeque<>();

    /** 本次连锁已经破坏的方块数。 */
    private int destroyed = 0;

    /** 热键是否处于按住状态。松开后已入队的连锁会继续执行完毕，但不再开始新的连锁。 */
    private boolean keyHeld = false;

    public PlayerChainState(UUID playerId) {
        this.playerId = playerId;
    }

    public UUID playerId() {
        return playerId;
    }

    public Deque<BlockPos> queue() {
        return queue;
    }

    public boolean isEmpty() {
        return queue.isEmpty();
    }

    public int destroyed() {
        return destroyed;
    }

    public void countDestroyed() {
        destroyed++;
    }

    public void resetChainCounter() {
        destroyed = 0;
    }

    public boolean isKeyHeld() {
        return keyHeld;
    }

    public void setKeyHeld(boolean held) {
        this.keyHeld = held;
    }

    /** 清空队列（工具损毁、饥饿耗尽、玩家离线等终止条件）。 */
    public void clear() {
        queue.clear();
    }
}
