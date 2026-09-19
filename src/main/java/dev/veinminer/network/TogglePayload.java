package dev.veinminer.network;

import dev.veinminer.VeinMiner;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * C2S 通道 {@code veinminer:toggle}：把「热键按住 / 松开」状态同步给服务端。
 *
 * <p>客户端只发送这一个包，破坏逻辑完全由服务端决定（PROMPT.md 第三节：禁止客户端预测绕过服务端权威）。</p>
 */
public record TogglePayload(boolean active) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<TogglePayload> ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(VeinMiner.MOD_ID, "toggle"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TogglePayload> CODEC =
            StreamCodec.of((buf, payload) -> payload.write(buf), TogglePayload::read);

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeBoolean(active);
    }

    private static TogglePayload read(RegistryFriendlyByteBuf buf) {
        return new TogglePayload(buf.readBoolean());
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
