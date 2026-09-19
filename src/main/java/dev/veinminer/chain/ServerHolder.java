package dev.veinminer.chain;

import net.minecraft.server.MinecraftServer;

/**
 * 持有当前逻辑服务端引用，供 tick 阶段查找玩家。
 *
 * <p>为什么需要它：{@code ServerTickEvents.END_SERVER_TICK} 会把 server 实例交给回调，
 * 但队列消费逻辑拆成了多个私有方法，为了不把 server 一路传参，这里保存一个引用。
 * 引用在服务端启动时设置、停止时清除，生命周期与逻辑服务端一致（单人游戏的内置服务端同样适用）。</p>
 */
public final class ServerHolder {

    private static MinecraftServer server;

    private ServerHolder() {
    }

    public static void set(MinecraftServer value) {
        server = value;
    }

    public static MinecraftServer server() {
        return server;
    }
}
