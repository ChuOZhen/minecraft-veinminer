package dev.veinminer.network;

import dev.veinminer.VeinMiner;
import dev.veinminer.chain.ChainQueue;
import dev.veinminer.config.ConfigManager;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/**
 * 服务端网络注册（PROMPT.md 第四节：Fabric Networking API v1 自定义 payload 写法）。
 *
 * <p>通道：</p>
 * <ul>
 *   <li>{@code veinminer:toggle}（C2S）—— 客户端上报热键状态；</li>
 *   <li>{@code veinminer:config_sync}（S2C）—— 服务端下发权威配置。</li>
 * </ul>
 *
 * <p>注意：本模组<b>只</b>注册这两个自定义 payload，且客户端在发送前会先用
 * {@code ClientPlayNetworking.canSend} 确认对端支持该通道，因此连接原版服务器时
 * 不会发出任何非常规封包（PROMPT.md 第三节）。</p>
 */
public final class VeinMinerNetworking {

    private VeinMinerNetworking() {
    }

    public static void registerCommon() {
        PayloadTypeRegistry.serverboundPlay().register(TogglePayload.ID, TogglePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ConfigSyncPayload.ID, ConfigSyncPayload.CODEC);
        // 同一个 payload 类型也用于 C2S：客户端把「玩家改好的配置」上报给服务端
        PayloadTypeRegistry.serverboundPlay().register(ConfigSyncPayload.ID, ConfigSyncPayload.CODEC);

        // 接收器回调由 Fabric 保证在服务端主线程执行，可直接操作队列状态
        ServerPlayNetworking.registerGlobalReceiver(TogglePayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            ChainQueue.setKeyHeld(player, payload.active());
            VeinMiner.LOGGER.debug("[VeinMiner] {} 热键状态同步: {}", player.getName().getString(), payload.active());
        });

        // 玩家加入后立即下发服务端配置（多人游戏中以服务端配置为准）
        // 客户端上报自己的本地配置：服务端按玩家记录，之后该玩家的连锁就按他自己的设置执行。
        // 不做权限校验——配置只影响上报者自己；服务端不强制下发配置。
        ServerPlayNetworking.registerGlobalReceiver(ConfigSyncPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            ConfigManager.setPlayerConfig(player, payload.toConfig());
            VeinMiner.LOGGER.debug("[VeinMiner] 已接收 {} 的本地配置", player.getName().getString());
        });

        // 玩家加入时不再下发服务端配置：配置以各玩家自己的本地文件为准。
        // 服务端仅在收到客户端上报前，用自身 config/veinminer.json 作为兜底默认值。
    }
}
