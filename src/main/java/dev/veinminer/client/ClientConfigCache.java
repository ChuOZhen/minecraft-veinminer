package dev.veinminer.client;

import dev.veinminer.config.ConfigManager;
import dev.veinminer.config.VeinMinerConfig;
import dev.veinminer.network.ConfigSyncPayload;
import dev.veinminer.network.TogglePayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * 客户端配置 + 「服务端是否装了本模组」的探测。
 *
 * <p><b>配置归属</b>：配置永远以<b>本地</b> {@code config/veinminer.json} 为准——只要本地装了模组，
 * 玩家自己的设置就对自己生效，不依赖服务端下发，也不需要 OP 权限。多人游戏中，本地配置会在
 * 进入世界时与每次保存后<b>上报给服务端</b>，服务端随后按该玩家的设置执行连锁
 * （因此玩家 A 开 64 个上限不会影响玩家 B）。</p>
 *
 * <p><b>降级</b>：若服务端没有安装本模组（{@code canSend} 为 false），连锁功能自动禁用并用聊天栏
 * 提示一次，此后不向该服务器发送任何自定义封包。</p>
 */
public final class ClientConfigCache {

    /** 多人游戏下开始探测前的等待 tick 数（等通道协商完成）。 */
    private static final int DETECT_DELAY_TICKS = 20;

    private static boolean serverSupported = false;
    private static boolean checked = false;
    private static boolean notified = false;
    private static boolean inMultiplayer = false;
    private static int ticksInWorld = 0;

    private ClientConfigCache() {
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || client.level == null) {
                ticksInWorld = 0;
                return;
            }
            if (checked) {
                return;
            }

            // 单人游戏：内置服务端就在本进程内，功能必然可用
            if (client.hasSingleplayerServer()) {
                checked = true;
                inMultiplayer = false;
                serverSupported = true;
                return;
            }

            if (++ticksInWorld < DETECT_DELAY_TICKS) {
                return;
            }
            checked = true;
            inMultiplayer = true;
            serverSupported = ClientPlayNetworking.canSend(TogglePayload.ID);
            if (serverSupported) {
                pushToServer(); // 进服后先把自己的本地配置同步一次
            } else {
                notifyUnsupported(client);
            }
        });

        // 断开连接时复位，避免状态残留
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());
    }

    private static void notifyUnsupported(Minecraft client) {
        if (notified || client.player == null) {
            return;
        }
        notified = true;
        client.player.sendSystemMessage(Component.translatable("veinminer.message.server_unsupported"));
    }

    /** 服务端是否装了本模组（决定能否发包、连锁是否可用）。 */
    public static boolean isServerSupported() {
        return serverSupported;
    }

    /** 当前是否处于多人游戏（用于界面提示文案）。 */
    public static boolean isInMultiplayer() {
        return inMultiplayer;
    }

    /** 生效配置：始终取本地文件。 */
    public static VeinMinerConfig effectiveConfig() {
        return ConfigManager.get().copy();
    }

    /**
     * 保存配置：写入本地 {@code config/veinminer.json}；
     * 多人游戏且服务端装了模组时，同时上报给服务端（仅影响自己）。
     */
    public static void save(VeinMinerConfig config) {
        ConfigManager.replace(config);
        pushToServer();
    }

    /** 把本地配置上报给服务端（仅在多人游戏且服务端装了模组时发送）。 */
    public static void pushToServer() {
        if (inMultiplayer && serverSupported) {
            ClientPlayNetworking.send(ConfigSyncPayload.from(ConfigManager.get()));
        }
    }

    public static void reset() {
        serverSupported = false;
        checked = false;
        notified = false;
        inMultiplayer = false;
        ticksInWorld = 0;
    }
}
