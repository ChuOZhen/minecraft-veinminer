package dev.veinminer.chain;

import net.minecraft.core.BlockPos;

/**
 * 防递归守卫（PROMPT.md 第三节「防递归」的落地实现）。
 *
 * <p>连锁破坏走的是原版 {@code ServerPlayerGameMode#tryBreakBlock}，
 * 因此它<b>同样会触发</b> {@code PlayerBlockBreakEvents.AFTER}。
 * 如果没有守卫，连锁产生的每一个方块破坏都会再启动一次 BFS 扫描，造成指数级扩散。</p>
 *
 * <p>本类提供两道防线：</p>
 * <ol>
 *   <li>{@link #isChaining()} —— 事件处理器看到该标志为 true 时直接 return，不启动新连锁；</li>
 *   <li>{@code ServerPlayerInteractionManagerMixin} 在破坏方法入口做同样的判定并计数
 *       （{@link #noteGuardedBreak(BlockPos)}），即使将来有其它代码路径直接调用破坏方法也不会漏判。</li>
 * </ol>
 *
 * <p>该标志只允许在<b>服务端主线程</b>读写：所有世界操作（方块破坏、实体变更）都被
 * Fabric 事件与 tick 回调约束在主线程执行，因此这里不需要额外同步；代码中保留了
 * 线程断言，一旦有人在别的线程误用会立刻抛错而不是静默产生竞态。</p>
 */
public final class ChainGuard {

    private static boolean chaining = false;
    private static Thread ownerThread = null;
    private static int depth = 0;

    /** 守卫期间经由原版破坏方法完成的破坏次数（用于调试与自测核对）。 */
    private static int guardedBreaks = 0;

    private ChainGuard() {
    }

    /** 当前是否正处于「连锁破坏引发的破坏」过程中。 */
    public static boolean isChaining() {
        return chaining;
    }

    /** 进入连锁破坏上下文：由破坏执行器在调用原版破坏方法之前调用。 */
    public static void begin() {
        Thread current = Thread.currentThread();
        if (ownerThread == null) {
            ownerThread = current;
        } else if (ownerThread != current) {
            // 只可能由编码错误引起：服务端世界逻辑必须留在主线程
            throw new IllegalStateException("[VeinMiner] 连锁破坏必须在服务端主线程执行，当前线程: " + current.getName());
        }
        chaining = true;
        depth++;
    }

    /** 退出连锁破坏上下文：必须放在 finally 中调用，确保标志一定会被清除。 */
    public static void end() {
        if (depth > 0) {
            depth--;
        }
        if (depth == 0) {
            chaining = false;
            ownerThread = null;
        }
    }

    /**
     * 由 Mixin 在 {@code tryBreakBlock} 入口调用：记录一次「受守卫保护的破坏」。
     *
     * <p>这个计数让「防递归是否真的生效」成为可观测事实：守卫期间的破坏次数应当等于
     * 队列实际消费的方块数。若该值远大于队列计数，说明有破坏绕过了执行器。</p>
     */
    public static void noteGuardedBreak(BlockPos pos) {
        guardedBreaks++;
    }

    public static int guardedBreaks() {
        return guardedBreaks;
    }

    /** 服务端关服/换维度时兜底重置，避免残留标志影响后续游戏。 */
    public static void reset() {
        chaining = false;
        ownerThread = null;
        depth = 0;
        guardedBreaks = 0;
    }
}
