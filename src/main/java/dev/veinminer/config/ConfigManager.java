package dev.veinminer.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.veinminer.VeinMiner;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 配置文件管理器：读写 {@code config/veinminer.json}。
 *
 * <p>多人游戏中以<b>服务端</b>配置为准：服务端在启动时加载自己的文件并作为唯一权威；
 * 客户端只保存自己的副本（用于单人世界 / 界面显示），不参与服务端的判定。</p>
 *
 * <p>注意：所有世界操作都要求服务端主线程，而本类的读写只在启动/关服/界面保存时发生，
 * 因此不需要额外同步。</p>
 */
public final class ConfigManager {

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    private static VeinMinerConfig active = new VeinMinerConfig();

    /**
     * 每个玩家生效的配置（由该玩家自己的客户端上报）。
     *
     * <p>设计取向：配置属于「本地玩家自己」——只要本地装了模组，玩家自己的设置就对自己生效；
     * 服务端只负责按该玩家的配置执行连锁，不做权限校验，也不强制下发服务端配置。
     * 服务端自己的 {@code config/veinminer.json} 仅作为「玩家尚未上报配置时」的默认值
     * （例如原版客户端、假玩家或数据包驱动的破坏）。</p>
     */
    private static final java.util.Map<java.util.UUID, VeinMinerConfig> PLAYER_CONFIGS = new java.util.HashMap<>();
    private static boolean dirty = false;

    private ConfigManager() {
    }

    public static Path configPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("veinminer.json");
    }

    /** 启动时加载；文件不存在则写入一份带默认值的配置。 */
    public static synchronized void load() {
        Path path = configPath();
        VeinMinerConfig loaded = null;

        if (Files.exists(path)) {
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                loaded = GSON.fromJson(reader, VeinMinerConfig.class);
            } catch (Exception e) {
                VeinMiner.LOGGER.error("[VeinMiner] 配置文件解析失败，将回退到默认配置: {}", path, e);
            }
        }

        if (loaded == null) {
            loaded = new VeinMinerConfig();
            dirty = true;
        }
        loaded.normalize();
        active = loaded;

        List<String> invalid = active.validateAgainstRegistry();
        if (!invalid.isEmpty()) {
            VeinMiner.LOGGER.warn("[VeinMiner] 以下白名单条目无法在当前方块注册表中解析（已忽略）: {}", invalid);
        }

        if (dirty) {
            save();
        } else {
            VeinMiner.LOGGER.info("[VeinMiner] 已加载配置: {}", path);
        }
    }

    /** 当前生效配置（只读使用；修改请走 {@link #mutate} 或 {@link #replace}）。 */
    public static synchronized VeinMinerConfig get() {
        return active;
    }

    /** 取该玩家生效的配置：优先用其客户端上报的，否则回退到服务端默认配置。 */
    public static synchronized VeinMinerConfig getFor(ServerPlayer player) {
        VeinMinerConfig perPlayer = PLAYER_CONFIGS.get(player.getUUID());
        return perPlayer != null ? perPlayer : active;
    }

    /** 记录某玩家客户端上报的配置。 */
    public static synchronized void setPlayerConfig(ServerPlayer player, VeinMinerConfig config) {
        config.normalize();
        PLAYER_CONFIGS.put(player.getUUID(), config);
    }

    /** 玩家离线时清理其配置缓存。 */
    public static synchronized void clearPlayerConfig(java.util.UUID uuid) {
        PLAYER_CONFIGS.remove(uuid);
    }

    /** 用新配置替换当前配置（单人游戏 GUI 保存等场景），并落盘。 */
    public static synchronized void replace(VeinMinerConfig config) {
        config.normalize();
        active = config;
        save();
    }

    /** 修改当前配置（在 mutator 中直接改字段），随后落盘。 */
    public static synchronized void mutate(java.util.function.Consumer<VeinMinerConfig> mutator) {
        mutator.accept(active);
        active.normalize();
        save();
    }

    public static synchronized void saveIfDirty() {
        if (dirty) {
            save();
        }
    }

    /** 立即写入磁盘。 */
    public static synchronized void save() {
        Path path = configPath();
        try {
            Files.createDirectories(path.getParent());
            try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                GSON.toJson(active, writer);
            }
            dirty = false;
            VeinMiner.LOGGER.info("[VeinMiner] 配置已保存: {}", path);
        } catch (IOException e) {
            VeinMiner.LOGGER.error("[VeinMiner] 配置写入失败: {}", path, e);
        }
    }
}
