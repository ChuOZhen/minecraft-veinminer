package dev.veinminer.mixin;

import dev.veinminer.chain.ChainGuard;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 防递归守卫的第二道防线（PROMPT.md 第三节「防递归」）。
 *
 * <p><b>注入点</b>：{@code ServerPlayerGameMode#destroyBlock(BlockPos)} 的 HEAD。</p>
 *
 * <p><b>理由</b>：事件 API（{@code PlayerBlockBreakEvents}）只告诉监听者「有方块被破坏」，
 * 不携带「是谁发起的」这一信息；而连锁破坏复用的正是本方法。把守卫点放在破坏方法的入口，
 * 可以在<b>最早</b>的位置判定破坏来源，即使将来有第三方模组或其它代码路径直接调用本方法，
 * 也不会绕过守卫再次触发扫描。</p>
 *
 * <p><b>行为</b>：仅做标记与断言，不取消、不修改任何原版行为；返回值、掉落、耐久、
 * 饥饿、经验、统计全部保持原版语义（PROMPT.md 第六节：不得绕过原版服务端权威逻辑）。</p>
 */
@Mixin(ServerPlayerGameMode.class)
public abstract class ServerPlayerInteractionManagerMixin {

    @Inject(method = "destroyBlock", at = @At("HEAD"))
    private void veinminer$guardChainRecursion(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (ChainGuard.isChaining()) {
            // 说明本次破坏由连锁队列发起：标记它，事件层看到该状态会跳过连锁扫描。
            ChainGuard.noteGuardedBreak(pos);
        }
    }
}
