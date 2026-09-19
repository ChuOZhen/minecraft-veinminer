package dev.veinminer.client;

import dev.veinminer.client.gui.VeinMinerConfigScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.minecraft.client.Minecraft;

/**
 * 客户端入口：只负责三件事（PROMPT.md 第三节）——
 * 监听热键、把「按住/松开」同步给服务端、本地视觉反馈 + 配置界面。
 *
 * <p>客户端<b>不</b>包含任何破坏逻辑：方块破坏一律由服务端在验证后执行。</p>
 */
public class VeinMinerClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        // 1. 热键：默认 V，可在「选项 -> 按键绑定」中修改
        VeinMinerKeybinds.register();

        // 2. 接收服务端下发的权威配置，并做「服务端未安装模组」的降级检测
        ClientConfigCache.register();

        // 3. 客户端命令 /veinminer：不依赖 ModMenu 也能打开图形化配置界面
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommands.literal("veinminer").executes(context -> {
                    Minecraft client = context.getSource().getClient();
                    client.execute(() -> client.setScreenAndShow(new VeinMinerConfigScreen(null)));
                    return 1;
                })));
    }
}
