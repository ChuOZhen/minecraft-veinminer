package dev.veinminer.client.gui;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * 分类式条目选择界面（工具白名单 / 物品白名单 / 黑名单共用）。
 *
 * <p>不再需要手输英文 ID：条目按<b>原版标签</b>分类列出，直接点击即可选中/取消：</p>
 * <ul>
 *   <li><b>工具白名单</b>：镐 {@code minecraft:pickaxes}、斧 {@code axes}、铲 {@code shovels}、
 *       锄 {@code hoes}、剑 {@code swords}；</li>
 *   <li><b>物品白名单 / 黑名单</b>：按「哪种工具能挖」分类，即
 *       {@code minecraft:mineable/pickaxe}、{@code mineable/axe}、{@code mineable/shovel}、
 *       {@code mineable/hoe}——所以斧类下面是所有原木/木板，铲类下面是泥土沙子等等。</li>
 * </ul>
 *
 * <p>三种操作方式：</p>
 * <ol>
 *   <li><b>点「分类」按钮</b>：在不同工具类别间循环切换；</li>
 *   <li><b>搜索框</b>：直接输入<b>中文名</b>（如「铁矿石」「钻石」）或 ID 片段实时过滤；</li>
 *   <li><b>鼠标滚轮</b>：上下翻页浏览。</li>
 * </ol>
 *
 * <p>条目左边的 {@code ✔} 表示已在列表中；点击条目即可加入或移除——因此不需要「添加」按钮，
 * 也不会再因为拼错 ID 而加不进去。</p>
 */
public class CategoryListScreen extends Screen {

    /** 条目类型：决定按「物品标签」还是「方块标签」收集候选。 */
    public enum Kind {
        /** 方块（物品白名单 / 黑名单）。 */
        BLOCK,
        /** 物品（工具白名单）。 */
        ITEM
    }

    /** 分类：每一项对应一组原版标签。 */
    private enum Category {
        PICKAXE("pickaxe", "pickaxes", "mineable/pickaxe"),
        AXE("axe", "axes", "mineable/axe"),
        SHOVEL("shovel", "shovels", "mineable/shovel"),
        HOE("hoe", "hoes", "mineable/hoe"),
        SWORD("sword", "swords", null),
        SELECTED("selected", null, null);

        final String name;
        final String itemTag;
        final String blockTag;

        Category(String name, String itemTag, String blockTag) {
            this.name = name;
            this.itemTag = itemTag;
            this.blockTag = blockTag;
        }

        String translationKey() {
            return "veinminer.screen.category." + this.name;
        }
    }

    private static final int WIDGET_WIDTH = 310;
    private static final int ROW_HEIGHT = 22;
    private static final int VISIBLE_ROWS = 6;
    private static final String TAG_NAMESPACE = "minecraft";

    private final Screen parent;
    private final String titleKey;
    private final Kind kind;
    private final List<String> selected;
    private final Consumer<List<String>> onConfirm;

    private final List<Button> rowButtons = new ArrayList<>();
    private final List<Entry> visibleEntries = new ArrayList<>();

    private int categoryIndex = 0;
    private String query = "";
    private int scrollOffset = 0;

    private EditBox searchBox;

    /** 一个候选条目：ID + 显示文案。 */
    private record Entry(String id, String label) {
    }

    public CategoryListScreen(Screen parent, String titleKey, Kind kind,
                              List<String> initial, Consumer<List<String>> onConfirm) {
        super(Component.translatable("veinminer.screen.list.title", Component.translatable(titleKey)));
        this.parent = parent;
        this.titleKey = titleKey;
        this.kind = kind;
        this.selected = new ArrayList<>(initial);
        this.onConfirm = onConfirm;
    }

    private Category[] categories() {
        // 方块没有「剑」分类
        return this.kind == Kind.ITEM
                ? new Category[]{Category.PICKAXE, Category.AXE, Category.SHOVEL, Category.HOE, Category.SWORD, Category.SELECTED}
                : new Category[]{Category.PICKAXE, Category.AXE, Category.SHOVEL, Category.HOE, Category.SELECTED};
    }

    private Category currentCategory() {
        Category[] all = categories();
        if (this.categoryIndex >= all.length) {
            this.categoryIndex = 0;
        }
        return all[this.categoryIndex];
    }

    @Override
    protected void init() {
        this.rowButtons.clear();

        int centerX = this.width / 2;
        int leftX = centerX - (WIDGET_WIDTH / 2);
        int y = 30;

        // 搜索框（支持中文名 / ID 片段）+ 分类切换
        this.searchBox = new EditBox(this.font, leftX, y, WIDGET_WIDTH - 106, 20,
                Component.translatable("veinminer.screen.list.search"));
        this.searchBox.setHint(Component.translatable("veinminer.screen.list.search"));
        this.searchBox.setMaxLength(64);
        this.searchBox.setValue(this.query);
        this.searchBox.setResponder(text -> {
            this.query = text;
            this.scrollOffset = 0;
            refreshRows();
        });
        addRenderableWidget(this.searchBox);

        addRenderableWidget(Button.builder(categoryLabel(), button -> {
                    this.categoryIndex = (this.categoryIndex + 1) % categories().length;
                    this.scrollOffset = 0;
                    button.setMessage(categoryLabel());
                    refreshRows();
                })
                .bounds(leftX + WIDGET_WIDTH - 100, y, 100, 20)
                .build());

        y += 26;

        // 列表行：预先创建固定数量的按钮，刷新时只改内容（避免重建导致搜索框失焦 / 中文输入被打断）
        for (int i = 0; i < VISIBLE_ROWS; i++) {
            final int index = i;
            Button row = Button.builder(Component.empty(), button -> onRowClicked(index))
                    .bounds(leftX, y + i * ROW_HEIGHT, WIDGET_WIDTH, 20)
                    .build();
            this.rowButtons.add(row);
            addRenderableWidget(row);
        }

        y += VISIBLE_ROWS * ROW_HEIGHT + 2;

        // 状态提示
        Button status = Button.builder(Component.empty(), button -> {
                })
                .bounds(leftX, y, WIDGET_WIDTH, 20)
                .build();
        status.active = false;
        addRenderableWidget(status);
        this.statusButton = status;

        // 底部按钮
        int bottomY = this.height - 32;
        addRenderableWidget(Button.builder(Component.translatable("veinminer.screen.list.confirm"), button -> {
                    this.onConfirm.accept(new ArrayList<>(this.selected));
                    if (this.minecraft != null) {
                        this.minecraft.setScreenAndShow(this.parent);
                    }
                })
                .bounds(centerX - 154, bottomY, 150, 20)
                .build());
        addRenderableWidget(Button.builder(Component.translatable("veinminer.screen.cancel"), button -> onClose())
                .bounds(centerX + 4, bottomY, 150, 20)
                .build());

        refreshRows();
    }

    private Button statusButton;

    /** 重新计算候选并刷新列表行。 */
    private void refreshRows() {
        List<Entry> all = buildCandidates();
        int max = Math.max(0, all.size() - VISIBLE_ROWS);
        if (this.scrollOffset > max) {
            this.scrollOffset = max;
        }
        if (this.scrollOffset < 0) {
            this.scrollOffset = 0;
        }

        this.visibleEntries.clear();
        for (int i = 0; i < VISIBLE_ROWS; i++) {
            int index = this.scrollOffset + i;
            this.visibleEntries.add(index < all.size() ? all.get(index) : null);
        }

        for (int i = 0; i < this.rowButtons.size(); i++) {
            Button row = this.rowButtons.get(i);
            Entry entry = this.visibleEntries.get(i);
            if (entry == null) {
                row.visible = false;
                continue;
            }
            row.visible = true;
            row.active = true;
            boolean chosen = this.selected.contains(entry.id);
            row.setMessage(Component.literal((chosen ? "\u2714 " : "   ") + entry.label));
        }

        if (this.statusButton != null) {
            this.statusButton.setMessage(Component.translatable("veinminer.screen.list.status",
                    this.selected.size(), all.size(),
                    all.isEmpty() ? 0 : this.scrollOffset + 1,
                    Math.min(all.size(), this.scrollOffset + VISIBLE_ROWS)));
        }
    }

    private Component categoryLabel() {
        return Component.translatable("veinminer.screen.list.category",
                Component.translatable(currentCategory().translationKey()));
    }

    private void onRowClicked(int index) {
        if (index < 0 || index >= this.visibleEntries.size()) {
            return;
        }
        Entry entry = this.visibleEntries.get(index);
        if (entry == null) {
            return;
        }
        if (!this.selected.remove(entry.id)) {
            this.selected.add(entry.id);
        }
        refreshRows();
    }

    /** 按「当前分类 + 搜索词」构建候选列表；已选项始终保留在结果里，方便取消。 */
    private List<Entry> buildCandidates() {
        Category category = currentCategory();
        List<String> ids = new ArrayList<>();

        if (category == Category.SELECTED) {
            ids.addAll(this.selected);
        } else if (this.kind == Kind.ITEM) {
            if (category.itemTag != null) {
                collectTag(BuiltInRegistries.ITEM, Registries.ITEM, category.itemTag, ids);
            }
        } else if (category.blockTag != null) {
            collectTag(BuiltInRegistries.BLOCK, Registries.BLOCK, category.blockTag, ids);
        }

        for (String chosen : this.selected) {
            if (!ids.contains(chosen)) {
                ids.add(chosen);
            }
        }

        String needle = this.query.trim().toLowerCase(Locale.ROOT);
        List<Entry> result = new ArrayList<>(ids.size());
        for (String id : ids) {
            String label = label(id);
            if (!needle.isEmpty()
                    && !id.toLowerCase(Locale.ROOT).contains(needle)
                    && !label.toLowerCase(Locale.ROOT).contains(needle)) {
                continue;
            }
            result.add(new Entry(id, label));
        }
        return result;
    }

    /** 收集某个标签下的所有条目 ID。 */
    private static <T> void collectTag(Registry<T> registry,
                                       ResourceKey<? extends Registry<T>> registryKey,
                                       String tagPath,
                                       List<String> out) {
        TagKey<T> tag = TagKey.create(registryKey, Identifier.fromNamespaceAndPath(TAG_NAMESPACE, tagPath));
        for (Holder<T> holder : registry.getTagOrEmpty(tag)) {
            Identifier id = registry.getKey(holder.value());
            if (id != null) {
                out.add(id.toString());
            }
        }
    }

    /** 把 ID 显示成「本地化名称 (命名空间:ID)」。 */
    private String label(String rawId) {
        Identifier id = Identifier.tryParse(rawId);
        if (id == null) {
            return rawId;
        }
        String localized = null;
        if (this.kind == Kind.ITEM) {
            Item item = BuiltInRegistries.ITEM.getValue(id);
            if (item != null) {
                localized = Component.translatable(item.getDescriptionId()).getString();
            }
        } else {
            Block block = BuiltInRegistries.BLOCK.getValue(id);
            if (block != null) {
                localized = Component.translatable(block.getDescriptionId()).getString();
            }
        }
        if (localized == null) {
            return rawId + " (?)";
        }
        return localized + " (" + rawId + ")";
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        int before = this.scrollOffset;
        this.scrollOffset -= (int) Math.signum(verticalAmount);
        refreshRows();
        return before != this.scrollOffset || super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(this.parent);
        }
    }
}
