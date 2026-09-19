package dev.veinminer.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.veinminer.VeinMiner;
import dev.veinminer.network.TogglePayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * 客户端热键：按住时把状态同步给服务端（默认 V，可在「选项 -> 按键绑定」中改）。
 *
 * <p>只在「状态发生变化」时发包（按下 / 松开各一次），不会每 tick 刷包。</p>
 *
 * <p>26.3 映射差异：按键分类不再是翻译键字符串，而是 {@link KeyMapping.Category} 对象
 * （需要先 {@code KeyMapping.Category.register(Identifier)}）；同时
 * {@code InputUtil.Type.KEYSYM} 已变为 {@code com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD}。</p>
 */
public final class VeinMinerKeybinds {

    public static final String KEY_TRANSLATION = "key.veinminer.chain";

    /** 本模组的按键分类（26.3 里分类必须注册，且由 Identifier 标识）。 */
    public static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath(VeinMiner.MOD_ID, "main"));

    private static KeyMapping chainKey;
    private static boolean lastPressed = false;

    private VeinMinerKeybinds() {
    }

    public static void register() {
        chainKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                KEY_TRANSLATION,
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_V, // 默认热键 V
                CATEGORY
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || chainKey == null) {
                lastPressed = false;
                return;
            }
            boolean pressed = chainKey.isDown();
            if (pressed == lastPressed) {
                return;
            }
            lastPressed = pressed;
            sendToggle(client, pressed);
        });

        // 断开连接时复位，避免下次进入游戏时状态残留
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            lastPressed = false;
            ClientConfigCache.reset();
        });
    }

    private static void sendToggle(Minecraft client, boolean pressed) {
        // 降级：服务端没有安装本模组时，绝不发送自定义封包
        if (!ClientConfigCache.isServerSupported()) {
            return;
        }
        ClientPlayNetworking.send(new TogglePayload(pressed));

        // 本地视觉反馈（动作栏）
        if (client.player != null) {
            client.player.sendOverlayMessage(
                    Component.translatable(pressed ? "veinminer.message.key_held" : "veinminer.message.key_released")
            );
        }
    }
}
