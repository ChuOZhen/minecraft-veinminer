package dev.veinminer.command;

import dev.veinminer.VeinMiner;
import dev.veinminer.chain.ChainQueue;
import dev.veinminer.config.ConfigManager;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 游戏内自测命令：{@code /veinminer selftest}（需要权限等级 2）。
 *
 * <p>把 PROMPT.md 自测清单里最关键的一条做成可一键复现的流程：</p>
 * <ol>
 *   <li>在玩家身旁铺一条 3×3×3（含对角）的铁矿矿脉；</li>
 *   <li>发一把铁镐并置入主手；</li>
 *   <li>把「热键按住」状态同步给服务端（等价于客户端按住 V）；</li>
 *   <li>用<b>原版路径</b>破坏矿脉中心方块，触发连锁；</li>
 *   <li>等待 {@value #WAIT_TICKS} 刻后统计：剩余矿石、背包内矿石、经验增量、队列残留。</li>
 * </ol>
 *
 * <p>全程走「事件 → BFS → 队列 → 原版破坏」的真实链路，因此结果可以反映连锁、分批与掉落拾取是否生效。</p>
 */
public final class VeinMinerSelfTest {

    /** 矿脉边长（3 即 3×3×3，含对角相连）。 */
    private static final int SIZE = 3;

    /** 触发到统计之间等待的游戏刻数。 */
    private static final int WAIT_TICKS = 40;

    /** 自动自测在玩家进入世界后的等待刻数（等区块与玩家状态稳定）。 */
    private static final int AUTO_START_DELAY = 60;

    /** 待检查的自测记录；由单一 tick 钩子消费，避免重复注册监听器。 */
    private static final List<PendingCheck> PENDING = new ArrayList<>();

    /** 待启动的自动自测（-Dveinminer.autotest=true 时排队）。 */
    private static final List<AutoStart> AUTO_STARTS = new ArrayList<>();

    private static boolean tickHookInstalled = false;

    private VeinMinerSelfTest() {
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("veinminer")
                        .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                        .then(Commands.literal("selftest")
                                .executes(context -> run(context.getSource())))));

        installTickHook();
    }

    /** 无人值守入口：-Dveinminer.autotest=true 时，玩家进入世界后自动跑一次自测。 */
    public static void registerAutoTest() {
        if (!Boolean.getBoolean("veinminer.autotest")) {
            return;
        }
        installTickHook();
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.getPlayer();
            AUTO_STARTS.add(new AutoStart(player, 0));
            AUTO_STARTS.add(new AutoStart(player, 1));
            VeinMiner.LOGGER.info("[VeinMiner] 自动自测已排队：玩家 {}", player.getName().getString());
        });
    }

    private static void installTickHook() {
        if (tickHookInstalled) {
            return;
        }
        tickHookInstalled = true;
        ServerTickEvents.END_SERVER_TICK.register(VeinMinerSelfTest::tick);
    }

    private static void tick(MinecraftServer server) {
        if (!AUTO_STARTS.isEmpty()) {
            Iterator<AutoStart> starts = AUTO_STARTS.iterator();
            while (starts.hasNext()) {
                AutoStart start = starts.next();
                if (--start.ticksLeft > 0) {
                    continue;
                }
                starts.remove();
                execute(start.player, start.scenario);
            }
        }

        if (PENDING.isEmpty()) {
            return;
        }
        Iterator<PendingCheck> iterator = PENDING.iterator();
        while (iterator.hasNext()) {
            PendingCheck check = iterator.next();
            if (--check.ticksLeft > 0) {
                continue;
            }
            iterator.remove();
            check.report();
        }
    }

    private static int run(CommandSourceStack source) {
        ServerPlayer player;
        try {
            player = source.getPlayerOrException();
        } catch (Exception e) {
            source.sendFailure(Component.literal("[VeinMiner] 该命令需要由玩家执行。"));
            return 0;
        }
        return execute(player, 0) ? 1 : 0;
    }

    /** 执行一次自测；返回是否成功触发。scenario=0 基础连锁，scenario=1 工具等级不足。 */
    private static boolean execute(ServerPlayer player, int scenario) {
        ServerLevel level = player.level();
        BlockPos center = player.blockPosition().offset(1, 0, 0);

        // 场景 1 用「木镐 + 钻石矿」：原版应拒绝破坏，连锁也不应发生
        var oreBlock = scenario == 1 ? Blocks.DIAMOND_ORE : Blocks.IRON_ORE;
        var toolItem = scenario == 1 ? Items.WOODEN_PICKAXE : Items.IRON_PICKAXE;

        List<BlockPos> vein = new ArrayList<>();
        int half = SIZE / 2;
        for (int dx = -half; dx <= half; dx++) {
            for (int dy = -half; dy <= half; dy++) {
                for (int dz = -half; dz <= half; dz++) {
                    BlockPos pos = center.offset(dx, dy, dz);
                    level.setBlockAndUpdate(pos, oreBlock.defaultBlockState());
                    vein.add(pos);
                }
            }
        }

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(toolItem));
        // 创造模式会绕过「工具等级」检查，自测必须在生存模式下进行才有意义
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        ChainQueue.setKeyHeld(player, true);

        int expected = vein.size() - 1; // 中心方块由命令自己破坏，其余应交给连锁
        int xpBefore = player.totalExperience;
        int oreBefore = countOre(player);

        boolean broke = player.gameMode.destroyBlock(center);
        if (!broke) {
            ChainQueue.setKeyHeld(player, false);
            if (scenario == 1) {
                // 预期结果：等级不足时原版拒绝破坏，连锁也不应发生
                player.sendSystemMessage(Component.literal(
                        "[VeinMiner] 场景2（木镐挖钻石矿）：原版拒绝破坏 ✅ 等级不足已跳过"));
                VeinMiner.LOGGER.info("[VeinMiner] selftest scenario2 => PASS (tool level insufficient, vanilla refused)");
            } else {
                player.sendSystemMessage(Component.literal("[VeinMiner] 自测中止：中心方块破坏失败（原版拒绝）。"));
                VeinMiner.LOGGER.warn("[VeinMiner] selftest aborted: center block not broken at {}", center);
            }
            return false;
        }

        player.sendSystemMessage(Component.literal(
                "[VeinMiner] 自测开始：放置 " + vein.size() + " 个 " + oreBlock.getName().getString() + " 并破坏中心，"
                        + WAIT_TICKS + " 刻后统计（blocksPerTick=" + ConfigManager.get().blocksPerTick
                        + ", maxBlocks=" + ConfigManager.get().maxBlocks + "）"));

        VeinMiner.LOGGER.info("[VeinMiner] selftest started at {} with {} ore", center, vein.size());
        PENDING.add(new PendingCheck(player, level, vein, expected, xpBefore, oreBefore));
        return true;
    }

    /** 统计玩家背包中（矿物 + 粗矿物）的总数量。 */
    private static int countOre(ServerPlayer player) {
        int total = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(Items.IRON_ORE) || stack.is(Items.RAW_IRON)
                    || stack.is(Items.DIAMOND_ORE) || stack.is(Items.DIAMOND)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** 待启动的自动自测。 */
    private static final class AutoStart {
        private final ServerPlayer player;
        private final int scenario;
        private int ticksLeft = AUTO_START_DELAY;

        AutoStart(ServerPlayer player, int scenario) {
            this.player = player;
            this.scenario = scenario;
            this.ticksLeft = AUTO_START_DELAY * (scenario + 1);
        }
    }

    /** 单次自测的待检查记录。 */
    private static final class PendingCheck {
        private final ServerPlayer player;
        private final ServerLevel level;
        private final List<BlockPos> vein;
        private final int expected;
        private final int xpBefore;
        private final int oreBefore;
        private int ticksLeft = WAIT_TICKS;

        PendingCheck(ServerPlayer player, ServerLevel level, List<BlockPos> vein,
                     int expected, int xpBefore, int oreBefore) {
            this.player = player;
            this.level = level;
            this.vein = vein;
            this.expected = expected;
            this.xpBefore = xpBefore;
            this.oreBefore = oreBefore;
        }

        void report() {
            ChainQueue.setKeyHeld(player, false);

            int oreLeft = 0;
            for (BlockPos pos : vein) {
                if (level.getBlockState(pos).is(Blocks.IRON_ORE)) {
                    oreLeft++;
                }
            }

            int inInventory = countOre(player) - oreBefore; // 本次自测真正入包的数量

            int destroyed = vein.size() - oreLeft;
            int xpGained = player.totalExperience - xpBefore;
            int queued = ChainQueue.pendingCount(player);

            player.sendSystemMessage(Component.literal(
                    "[VeinMiner] 自测结果：已破坏 " + destroyed + "/" + vein.size()
                            + "（预期 " + expected + " 个由连锁完成）"
                            + "，剩余 " + oreLeft
                            + "，背包矿石 " + inInventory
                            + "，经验 +" + xpGained
                            + "，队列剩余 " + queued));
            int configMax = ConfigManager.get().maxBlocks;
            int allowed = configMax > 0 ? Math.min(expected, configMax) : expected;
            boolean pass = destroyed >= allowed && queued == 0;
            player.sendSystemMessage(Component.literal(pass
                    ? "[VeinMiner] 自测通过 ✅"
                    : "[VeinMiner] 自测未通过 ❌（请附上 run/logs/latest.log）"));
            VeinMiner.LOGGER.info("[VeinMiner] selftest => destroyed {}/{}, left {}, inventory {}, xp +{}, queued {} => {}",
                    destroyed, vein.size(), oreLeft, inInventory, xpGained, queued, pass ? "PASS" : "FAIL");
        }
    }
}
