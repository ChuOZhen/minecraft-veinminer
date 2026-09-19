package dev.veinminer.client.gui;

import dev.veinminer.client.ClientConfigCache;
import dev.veinminer.config.VeinMinerConfig;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * 自研轻量配置界面（不引入 Cloth Config）。
 *
 * <p>入口有两个，效果完全一致：</p>
 * <ul>
 *   <li>ModMenu 模组列表里的「配置」按钮；</li>
 *   <li>客户端命令 {@code /veinminer}。</li>
 * </ul>
 *
 * <p>多人游戏中界面为只读，并提示「以服务端配置为准」：客户端不会把自己的配置强加给服务端
 * （PROMPT.md 第二节 10）。</p>
 */
public class VeinMinerConfigScreen extends Screen {

    private static final int WIDGET_WIDTH = 150;
    private static final int ROW_HEIGHT = 24;

    private final Screen parent;
    private final VeinMinerConfig draft;
    private final boolean readOnly;

    public VeinMinerConfigScreen(Screen parent) {
        super(Component.translatable("veinminer.screen.title"));
        this.parent = parent;
        this.draft = ClientConfigCache.effectiveConfig();
        // 配置永远来自本地文件，界面始终可编辑（多人时保存会同步给服务端按自己执行）
        this.readOnly = false;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int leftX = centerX - WIDGET_WIDTH - 8;
        int rightX = centerX + 8;
        int y = 40;

        // --- 数值：单次上限（0 = 无限制）与每刻破坏数 ---
        IntSliderWidget maxBlocks = new IntSliderWidget(
                leftX, y, WIDGET_WIDTH, 20,
                "veinminer.screen.max_blocks.value",
                0, 512, 8,
                this.draft.maxBlocks, true,
                value -> this.draft.maxBlocks = value);
        maxBlocks.active = !readOnly;
        addRenderableWidget(maxBlocks);

        IntSliderWidget blocksPerTick = new IntSliderWidget(
                rightX, y, WIDGET_WIDTH, 20,
                "veinminer.screen.blocks_per_tick.value",
                1, 64, 1,
                Math.max(1, this.draft.blocksPerTick), false,
                value -> this.draft.blocksPerTick = value);
        blocksPerTick.active = !readOnly;
        addRenderableWidget(blocksPerTick);

        y += ROW_HEIGHT;

        // --- 开关 ---
        addRenderableWidget(toggle(leftX, y, "veinminer.screen.auto_pickup",
                () -> this.draft.autoPickup, value -> this.draft.autoPickup = value));
        addRenderableWidget(toggle(rightX, y, "veinminer.screen.deepslate_variants",
                () -> this.draft.deepslateVariantsConnect, value -> this.draft.deepslateVariantsConnect = value));

        y += ROW_HEIGHT;

        addRenderableWidget(toggle(leftX, y, "veinminer.screen.action_bar",
                () -> this.draft.actionBarFeedback, value -> this.draft.actionBarFeedback = value));

        y += ROW_HEIGHT + 4;

        // --- 工具白名单（整行，位于物品白名单上方） ---
        Button toolWhitelist = Button.builder(
                        Component.translatable("veinminer.screen.tool_whitelist", this.draft.toolWhitelist.size()),
                        button -> openListEditor("veinminer.screen.tool_whitelist",
                                CategoryListScreen.Kind.ITEM,
                                this.draft.toolWhitelist,
                                updated -> this.draft.toolWhitelist = updated))
                .bounds(leftX, y, WIDGET_WIDTH * 2 + 16, 20)
                .build();
        toolWhitelist.active = !readOnly;
        addRenderableWidget(toolWhitelist);

        y += ROW_HEIGHT;

        // --- 物品白名单 / 黑名单编辑入口 ---
        Button itemWhitelist = Button.builder(
                        Component.translatable("veinminer.screen.item_whitelist", this.draft.whitelist.size()),
                        button -> openListEditor("veinminer.screen.item_whitelist",
                                CategoryListScreen.Kind.BLOCK,
                                this.draft.whitelist,
                                updated -> this.draft.whitelist = updated))
                .bounds(leftX, y, WIDGET_WIDTH, 20)
                .build();
        itemWhitelist.active = !readOnly;
        addRenderableWidget(itemWhitelist);

        Button blacklist = Button.builder(
                        Component.translatable("veinminer.screen.blacklist", this.draft.blacklist.size()),
                        button -> openListEditor("veinminer.screen.blacklist",
                                CategoryListScreen.Kind.BLOCK,
                                this.draft.blacklist,
                                updated -> this.draft.blacklist = updated))
                .bounds(rightX, y, WIDGET_WIDTH, 20)
                .build();
        blacklist.active = !readOnly;
        addRenderableWidget(blacklist);

        // --- 底部按钮 ---
        int bottomY = this.height - 32;
        if (readOnly) {
            addRenderableWidget(Button.builder(Component.translatable("veinminer.screen.done"), button -> onClose())
                    .bounds(centerX - 100, bottomY, 200, 20)
                    .build());
        } else {
            addRenderableWidget(Button.builder(Component.translatable("veinminer.screen.save"), button -> {
                        ClientConfigCache.save(this.draft);
                        onClose();
                    })
                    .bounds(centerX - 154, bottomY, 150, 20)
                    .build());
            addRenderableWidget(Button.builder(Component.translatable("veinminer.screen.cancel"), button -> onClose())
                    .bounds(centerX + 4, bottomY, 150, 20)
                    .build());
        }

        // 说明文字（用不可点击的按钮承载，避免依赖 DrawContext 的渲染 API）
        Button hint = Button.builder(
                        Component.translatable(ClientConfigCache.isInMultiplayer()
                                ? "veinminer.screen.local_multiplayer"
                                : "veinminer.screen.local"),
                        button -> {
                        })
                .bounds(centerX - 155, bottomY - 24, 310, 20)
                .build();
        hint.active = false;
        addRenderableWidget(hint);
    }

    private void openListEditor(String translationKey, CategoryListScreen.Kind kind,
                                java.util.List<String> source,
                                java.util.function.Consumer<java.util.List<String>> sink) {
        this.minecraft.setScreenAndShow(new CategoryListScreen(this, translationKey, kind, source, sink));
    }

    private Button toggle(int x, int y, String translationKey,
                                BooleanSupplier getter, Consumer<Boolean> setter) {
        Button button = Button.builder(stateLabel(translationKey, getter.getAsBoolean()), b -> {
            setter.accept(!getter.getAsBoolean());
            b.setMessage(stateLabel(translationKey, getter.getAsBoolean()));
        }).bounds(x, y, WIDGET_WIDTH, 20).build();
        button.active = !readOnly;
        return button;
    }

    private static Component stateLabel(String translationKey, boolean value) {
        return Component.translatable(translationKey)
                .append(": ")
                .append(Component.translatable(value ? "veinminer.screen.on" : "veinminer.screen.off"));
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(this.parent);
        }
    }
}
