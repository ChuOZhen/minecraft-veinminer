package dev.veinminer.network;

import dev.veinminer.VeinMiner;
import dev.veinminer.config.VeinMinerConfig;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C 通道 {@code veinminer:config_sync}：服务端把自己的配置下发给客户端。
 *
 * <p>用途：多人游戏中「以服务端配置为准」。客户端拿到后缓存起来，用于
 * （1）配置界面显示真实生效值并置为只读提示，（2）让玩家知道当前服务端允许的连锁规模。</p>
 *
 * <p>编码使用手写 codec（而非 tuple 组合），避免字段数量增长时受元组重载数量限制。</p>
 */
public record ConfigSyncPayload(int maxBlocks,
                                int blocksPerTick,
                                boolean autoPickup,
                                boolean deepslateVariantsConnect,
                                boolean actionBarFeedback,
                                List<String> toolWhitelist,
                                List<String> whitelist,
                                List<String> blacklist) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ConfigSyncPayload> ID =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(VeinMiner.MOD_ID, "config_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ConfigSyncPayload> CODEC =
            StreamCodec.of((buf, payload) -> payload.write(buf), ConfigSyncPayload::read);

    public static ConfigSyncPayload from(VeinMinerConfig config) {
        return new ConfigSyncPayload(
                config.maxBlocks,
                config.blocksPerTick,
                config.autoPickup,
                config.deepslateVariantsConnect,
                config.actionBarFeedback,
                List.copyOf(config.toolWhitelist),
                List.copyOf(config.whitelist),
                List.copyOf(config.blacklist)
        );
    }

    public VeinMinerConfig toConfig() {
        VeinMinerConfig config = new VeinMinerConfig();
        config.maxBlocks = maxBlocks;
        config.blocksPerTick = blocksPerTick;
        config.autoPickup = autoPickup;
        config.deepslateVariantsConnect = deepslateVariantsConnect;
        config.actionBarFeedback = actionBarFeedback;
        config.toolWhitelist = new ArrayList<>(toolWhitelist);
        config.whitelist = new ArrayList<>(whitelist);
        config.blacklist = new ArrayList<>(blacklist);
        config.normalize();
        return config;
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(maxBlocks);
        buf.writeVarInt(blocksPerTick);
        buf.writeBoolean(autoPickup);
        buf.writeBoolean(deepslateVariantsConnect);
        buf.writeBoolean(actionBarFeedback);
        writeList(buf, toolWhitelist);
        writeList(buf, whitelist);
        writeList(buf, blacklist);
    }

    private static ConfigSyncPayload read(RegistryFriendlyByteBuf buf) {
        int maxBlocks = buf.readVarInt();
        int blocksPerTick = buf.readVarInt();
        boolean autoPickup = buf.readBoolean();
        boolean variants = buf.readBoolean();
        boolean feedback = buf.readBoolean();
        List<String> toolWhitelist = readList(buf);
        List<String> whitelist = readList(buf);
        List<String> blacklist = readList(buf);
        return new ConfigSyncPayload(maxBlocks, blocksPerTick, autoPickup, variants, feedback,
                toolWhitelist, whitelist, blacklist);
    }

    private static void writeList(RegistryFriendlyByteBuf buf, List<String> values) {
        buf.writeVarInt(values.size());
        for (String value : values) {
            buf.writeUtf(value);
        }
    }

    private static List<String> readList(RegistryFriendlyByteBuf buf) {
        int size = buf.readVarInt();
        List<String> values = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            values.add(buf.readUtf());
        }
        return values;
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
