package dev.veinminer.config;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * VeinMiner 配置数据模型（对应 config/veinminer.json）。
 *
 * <p>字段说明见 README「配置字段表」。字段名与 JSON 键名一一对应，
 * 使用 Gson 直接序列化，因此<b>不要随意重命名字段</b>，否则会破坏已有配置文件。</p>
 */
public class VeinMinerConfig {

    /**
     * 内置白名单：全部原版矿物（石头变体 + 深板岩变体 + 下界矿物 + 远古残骸）。
     *
     * <p>共 19 项，对照 26.3 的方块注册表逐项核实（{@code net.minecraft.world.level.block.Blocks} 常量）；
     * 若 26.3 注册表与常见 1.21.x 资料存在差异，以 {@link Registries#BLOCK} 实际内容为准，
     * 启动校验日志会打印无法解析的 ID（见 {@link #validateAgainstRegistry()}）。</p>
     */
    /**
     * 内置工具白名单：默认只允许镐类工具触发连锁。
     * 该列表留空表示「不限制工具」。
     */
    public static final List<String> DEFAULT_TOOL_WHITELIST = List.of(
            "minecraft:wooden_pickaxe",
            "minecraft:stone_pickaxe",
            "minecraft:iron_pickaxe",
            "minecraft:golden_pickaxe",
            "minecraft:diamond_pickaxe",
            "minecraft:netherite_pickaxe"
    );

    public static final List<String> DEFAULT_WHITELIST = List.of(
            "minecraft:coal_ore",
            "minecraft:deepslate_coal_ore",
            "minecraft:copper_ore",
            "minecraft:deepslate_copper_ore",
            "minecraft:iron_ore",
            "minecraft:deepslate_iron_ore",
            "minecraft:gold_ore",
            "minecraft:deepslate_gold_ore",
            "minecraft:diamond_ore",
            "minecraft:deepslate_diamond_ore",
            "minecraft:emerald_ore",
            "minecraft:deepslate_emerald_ore",
            "minecraft:redstone_ore",
            "minecraft:deepslate_redstone_ore",
            "minecraft:lapis_ore",
            "minecraft:deepslate_lapis_ore",
            "minecraft:nether_gold_ore",
            "minecraft:nether_quartz_ore",
            "minecraft:ancient_debris"
    );

    /** 单次连锁最多破坏的方块数；0 表示无限制。 */
    public int maxBlocks = 64;

    /** 每个游戏刻最多破坏的方块数（分批破坏，禁止瞬间清空）。 */
    public int blocksPerTick = 8;

    /** 破坏后的掉落物是否自动尝试放入玩家背包；放不下的在原位置正常掉出。 */
    public boolean autoPickup = true;

    /**
     * 深板岩变体与石质变体是否互相连通。
     * 默认关闭（严格按方块 ID 传播）；开启后 deepslate_iron_ore 与 iron_ore 视为同一矿脉。
     */
    public boolean deepslateVariantsConnect = false;

    /** 是否向玩家显示动作栏反馈（「连锁采集中」等提示）。 */
    public boolean actionBarFeedback = true;

    /**
     * 工具白名单（物品 ID 列表）：只有主手物品在其中时才触发连锁。
     * 留空表示不限制工具；工具等级不足的方块仍会被原版规则跳过。
     */
    public List<String> toolWhitelist = new ArrayList<>(DEFAULT_TOOL_WHITELIST);

    /** 物品白名单（方块 ID 列表）：允许被连锁破坏的方块。 */
    public List<String> whitelist = new ArrayList<>(DEFAULT_WHITELIST);

    /** 黑名单（方块 ID 列表）；优先级高于白名单。 */
    public List<String> blacklist = new ArrayList<>();

    // ---- 运行时索引（不写入 JSON） ----

    private transient List<Block> whitelistBlocks = List.of();
    private transient List<Item> toolWhitelistItems = List.of();
    private transient List<Block> blacklistBlocks = List.of();

    /** 校正非法数值并重建运行时索引。任何来源（文件 / 网络 / GUI）的配置都应先过这一步。 */
    public void normalize() {
        if (maxBlocks < 0) {
            maxBlocks = 0;
        }
        if (blocksPerTick < 1) {
            blocksPerTick = 1;
        }
        // 上限 256/刻：即使配置写错也不会造成单刻雪崩
        if (blocksPerTick > 256) {
            blocksPerTick = 256;
        }
        if (toolWhitelist == null) {
            toolWhitelist = new ArrayList<>(DEFAULT_TOOL_WHITELIST);
        }
        if (whitelist == null) {
            whitelist = new ArrayList<>(DEFAULT_WHITELIST);
        }
        if (blacklist == null) {
            blacklist = new ArrayList<>();
        }
        whitelistBlocks = parseIds(whitelist);
        toolWhitelistItems = parseItems(toolWhitelist);
        blacklistBlocks = parseIds(blacklist);
    }

    private static List<Item> parseItems(List<String> ids) {
        List<Item> result = new ArrayList<>(ids.size());
        for (String raw : ids) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            Identifier id = parseIdentifier(raw);
            if (id == null) {
                continue;
            }
            Item item = BuiltInRegistries.ITEM.getValue(id);
            if (item != null) {
                result.add(item);
            }
        }
        return List.copyOf(result);
    }

    private static List<Block> parseIds(List<String> ids) {
        List<Block> result = new ArrayList<>(ids.size());
        for (String raw : ids) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            Identifier id = parseIdentifier(raw);
            if (id == null) {
                continue;
            }
            if (!BuiltInRegistries.BLOCK.containsKey(id)) {
                continue;
            }
            Block block = BuiltInRegistries.BLOCK.getValue(id);
            if (block != null) {
                result.add(block);
            }
        }
        return List.copyOf(result);
    }

    /**
     * 宽松解析方块 ID：允许省略命名空间（默认 minecraft）。
     * 用户手写配置时 {@code iron_ore} 与 {@code minecraft:iron_ore} 等价。
     */
    public static Identifier parseIdentifier(String raw) {
        String value = raw.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty()) {
            return null;
        }
        if (!value.contains(":")) {
            value = "minecraft:" + value;
        }
        return Identifier.tryParse(value);
    }

    /** 判断某个方块是否允许被连锁破坏：必须先命中白名单，且不得命中黑名单。 */
    public boolean isAllowed(Block block) {
        if (blacklistBlocks.contains(block)) {
            return false;
        }
        return whitelistBlocks.contains(block);
    }

    /** 启动期校验：返回白名单中无法在 26.3 注册表解析出的 ID，供日志提示。 */
    public List<String> validateAgainstRegistry() {
        List<String> invalid = new ArrayList<>();
        for (String raw : whitelist) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            Identifier id = parseIdentifier(raw);
            if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) {
                invalid.add(raw);
            }
        }
        return invalid;
    }

    /** 工具白名单判定：列表为空表示不限制任何工具。 */
    public boolean isToolAllowed(ItemStack tool) {
        if (toolWhitelistItems.isEmpty()) {
            return true;
        }
        return toolWhitelistItems.contains(tool.getItem());
    }

    public List<Block> whitelistBlocks() {
        return whitelistBlocks;
    }

    public List<Block> blacklistBlocks() {
        return blacklistBlocks;
    }

    /** 深拷贝，供 GUI / 网络同步使用，避免直接暴露活动配置。 */
    public VeinMinerConfig copy() {
        VeinMinerConfig copy = new VeinMinerConfig();
        copy.maxBlocks = maxBlocks;
        copy.blocksPerTick = blocksPerTick;
        copy.autoPickup = autoPickup;
        copy.deepslateVariantsConnect = deepslateVariantsConnect;
        copy.actionBarFeedback = actionBarFeedback;
        copy.toolWhitelist = new ArrayList<>(toolWhitelist);
        copy.whitelist = new ArrayList<>(whitelist);
        copy.blacklist = new ArrayList<>(blacklist);
        copy.normalize();
        return copy;
    }

    /** 把 {@code other} 的内容写回本对象（GUI 保存用）。 */
    public void applyFrom(VeinMinerConfig other) {
        this.maxBlocks = other.maxBlocks;
        this.blocksPerTick = other.blocksPerTick;
        this.autoPickup = other.autoPickup;
        this.deepslateVariantsConnect = other.deepslateVariantsConnect;
        this.actionBarFeedback = other.actionBarFeedback;
        this.toolWhitelist = new ArrayList<>(other.toolWhitelist);
        this.whitelist = new ArrayList<>(other.whitelist);
        this.blacklist = new ArrayList<>(other.blacklist);
        normalize();
    }
}
