package dev.veinminer;

import dev.veinminer.chain.ChainQueue;
import dev.veinminer.command.VeinMinerSelfTest;
import dev.veinminer.config.ConfigManager;
import dev.veinminer.event.BlockBreakHandler;
import dev.veinminer.network.VeinMinerNetworking;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 通用入口（main entrypoint），逻辑服务端与客户端都会加载。
 *
 * <p>架构约定（见 PROMPT.md 第三节）：连锁破坏的全部逻辑只在<b>逻辑服务端</b>执行，
 * 单人游戏的内置服务端天然生效；客户端只负责热键、按键状态同步与本地视觉反馈。
 * 因此本类注册的内容全部是服务端安全的（事件、网络接收器、tick 队列）。</p>
 */
public class VeinMiner implements ModInitializer {
    public static final String MOD_ID = "veinminer";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        // 1. 配置：服务端加载自己的 config/veinminer.json（多人游戏中以服务端配置为准）
        ConfigManager.load();

        // 2. 网络：注册 veinminer:toggle (C2S) 与 veinminer:config_sync (S2C) 的 payload 类型与接收器
        VeinMinerNetworking.registerCommon();

        // 3. 事件：挂接玩家破坏方块事件，作为连锁的触发点
        BlockBreakHandler.register();

        // 4. 队列：服务端主线程逐刻推进破坏队列（禁止一次性瞬间破坏）
        ChainQueue.register();

        // 5. 游戏内自测命令：/veinminer selftest（需要权限等级 2）
        VeinMinerSelfTest.register();
        VeinMinerSelfTest.registerAutoTest();

        // 5. 关服时落盘配置
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> ConfigManager.saveIfDirty());

        LOGGER.info("[VeinMiner] server-side chain logic initialised (minecraft 26.3)");
    }
}
