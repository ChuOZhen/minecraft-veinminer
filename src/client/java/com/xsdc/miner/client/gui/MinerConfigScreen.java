package com.xsdc.miner.client.gui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;

import com.xsdc.miner.config.MinerConfig;
import com.xsdc.miner.config.MinerConfigCodec;
import com.xsdc.miner.config.ModeSettings;
import com.xsdc.miner.config.WhitelistRules;
import com.xsdc.miner.network.ConfigSaveRequestPayload;
import com.xsdc.miner.network.ConfigSaveResultPayload;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Card-style configuration screen. The server owns the configuration; this
 * screen displays a whitelist resolved into tool-usable blocks, supports
 * per-block include/exclude toggles and an advanced raw-entry view, and saves
 * with optimistic concurrency protection.
 */
@Environment(EnvType.CLIENT)
public class MinerConfigScreen extends Screen {
	public enum Page {
		BASIC,
		WHITELIST,
		ADVANCED
	}

	private record Rect(int x, int y, int width, int height) {
		int right() {
			return this.x + this.width;
		}

		int bottom() {
			return this.y + this.height;
		}
	}

	private static final int MODE_COUNT = MinerConfig.MODE_ORDER.size();
	private static final int TAB_HEIGHT = 18;
	private static final int BUTTON_HEIGHT = 18;
	private static final int CELL_SIZE = 22;
	private static final int CELL_GAP = 2;
	private static final int MAX_SEARCH_LENGTH = 64;
	private static final int MAX_TEXT_CHARS = 65_536;
	private static final int MAX_TEXT_LINES = 4_096;

	private final boolean canEdit;
	private final boolean parsed;
	private final int configVersion;
	private long baseRevision;

	private boolean globalEnabled;
	private final boolean[] modeEnabled = new boolean[MODE_COUNT];
	private final String[] maxBlocksDraft = new String[MODE_COUNT];
	private List<String> whitelistEntries;
	private List<String> excludedEntries;

	private MinerConfig baseline;
	private MinerConfig pendingSaveConfig;
	private Page page;
	private MinerTool selectedTool = MinerTool.PICKAXE;
	private String searchQuery = "";
	private int toolPage;
	private boolean saving;
	private boolean closeOnSaveSuccess;
	private boolean updatingWidgets;
	private Component status = Component.empty();
	private int statusColor = MinerTheme.TEXT;

	private MinerBlockCatalog catalog;
	private WhitelistRules rules;
	private Button saveButton;
	private Button closeButton;
	private Button globalButton;
	private final Button[] modeButtons = new Button[MODE_COUNT];
	private final EditBox[] maxBlocksFields = new EditBox[MODE_COUNT];
	private EditBox searchBox;
	private Button previousPageButton;
	private Button nextPageButton;
	private BlockCell[] blockCells;
	private MultiLineEditBox whitelistBox;
	private MultiLineEditBox excludedBox;

	private Rect panel;
	private Rect content;
	private Rect basicCard1;
	private Rect basicCard2;
	private Rect whitelistCard;
	private Rect gridRect;
	private Rect advancedCard1;
	private Rect advancedCard2;

	private int headerTitleX;
	private int headerTitleY;
	private int headerTitleWidth;
	private int footerY;
	private int footerStatusWidth;
	private int whitelistInnerX;
	private int whitelistInnerWidth;
	private int legendY;
	private int searchRowY;
	private int pageIndicatorX;
	private int pageIndicatorWidth;

	private int enabledCount;
	private int filteredCount;
	private int totalCount;
	private int pageCount = 1;

	public MinerConfigScreen(String configJson, boolean canEdit, long baseRevision) {
		this(configJson, canEdit, baseRevision, null);
	}

	MinerConfigScreen(String configJson, boolean canEdit, long baseRevision, Page preferredPage) {
		super(Component.translatable("gui.miner.title"));
		this.canEdit = canEdit;
		this.baseRevision = baseRevision;

		MinerConfig loaded = null;
		String parseError = null;
		try {
			loaded = MinerConfigCodec.fromJson(configJson);
		} catch (RuntimeException e) {
			parseError = errorMessage(e);
		}

		if (loaded == null) {
			loaded = MinerConfig.defaults();
			this.parsed = false;
			this.status = Component.translatable("gui.miner.error.invalid_config", shorten(parseError, 48));
			this.statusColor = MinerTheme.ERROR;
		} else {
			this.parsed = true;
		}

		this.configVersion = loaded.configVersion();
		this.globalEnabled = loaded.enabled();
		for (int i = 0; i < MODE_COUNT; i++) {
			ModeSettings settings = loaded.mode(MinerConfig.MODE_ORDER.get(i));
			this.modeEnabled[i] = settings.enabled();
			this.maxBlocksDraft[i] = Integer.toString(settings.maxBlocks());
		}
		this.whitelistEntries = new ArrayList<>(loaded.whitelist());
		this.excludedEntries = new ArrayList<>(loaded.excludedBlocks());
		this.baseline = loaded;

		WhitelistRules initialRules = WhitelistRules.compile(
				this.whitelistEntries,
				this.excludedEntries,
				false);
		this.rules = initialRules;
		boolean invalidEntries = initialRules.hasInvalidEntries() || initialRules.hasInvalidExcludedEntries();

		if (this.parsed) {
			if (invalidEntries) {
				this.status = Component.translatable("gui.miner.error.invalid_entries");
				this.statusColor = MinerTheme.ERROR;
			} else if (!this.canEdit) {
				this.status = Component.translatable("gui.miner.read_only");
				this.statusColor = MinerTheme.WARNING;
			}
		}

		Page initial = preferredPage == null ? Page.BASIC : preferredPage;
		if (!this.parsed) {
			initial = Page.BASIC;
		} else if (invalidEntries) {
			initial = Page.ADVANCED;
		}
		this.page = initial;
	}

	boolean canEdit() {
		return this.canEdit;
	}

	@Override
	protected void init() {
		super.init();
		this.updatingWidgets = true;
		try {
			this.basicCard1 = null;
			this.basicCard2 = null;
			this.whitelistCard = null;
			this.gridRect = null;
			this.advancedCard1 = null;
			this.advancedCard2 = null;
			this.saveButton = null;
			this.closeButton = null;
			this.globalButton = null;
			this.searchBox = null;
			this.previousPageButton = null;
			this.nextPageButton = null;
			this.blockCells = null;
			this.whitelistBox = null;
			this.excludedBox = null;
			Arrays.fill(this.modeButtons, null);
			Arrays.fill(this.maxBlocksFields, null);

			computeLayout();
			addPageTabs();
			switch (this.page) {
				case BASIC -> initBasicPage();
				case WHITELIST -> initWhitelistPage();
				case ADVANCED -> initAdvancedPage();
			}
			addFooterWidgets();
			updateSaveButtonState();
		} finally {
			this.updatingWidgets = false;
		}
	}

	private void computeLayout() {
		this.panel = new Rect(
				6,
				6,
				Math.max(1, this.width - 12),
				Math.max(1, this.height - 12));
		int headerY = this.panel.y() + 4;
		this.headerTitleY = headerY + (TAB_HEIGHT - this.font.lineHeight) / 2;
		int contentTop = headerY + TAB_HEIGHT + 4;
		this.footerY = this.panel.bottom() - 4 - BUTTON_HEIGHT;
		int contentBottom = this.footerY - 4;
		this.content = new Rect(
				this.panel.x() + 4,
				contentTop,
				Math.max(1, this.panel.width() - 8),
				Math.max(1, contentBottom - contentTop));
	}

	private void addPageTabs() {
		Page[] pages = Page.values();
		Component[] labels = new Component[pages.length];
		int[] widths = new int[pages.length];
		int gap = 2;
		for (int i = 0; i < pages.length; i++) {
			labels[i] = pageLabel(pages[i]);
			widths[i] = Math.max(40, this.font.width(labels[i]) + 14);
		}
		int total = 0;
		for (int width : widths) {
			total += width;
		}
		total += gap * (pages.length - 1);
		int available = this.panel.width() - 8;
		if (total > available) {
			int each = Math.max(24, (available - gap * (pages.length - 1)) / pages.length);
			Arrays.fill(widths, each);
			total = each * pages.length + gap * (pages.length - 1);
		}

		int tabsX = this.panel.right() - 4 - total;
		this.headerTitleX = this.panel.x() + 6;
		this.headerTitleWidth = Math.max(0, tabsX - 4 - this.headerTitleX);
		int y = this.panel.y() + 4;
		for (int i = 0; i < pages.length; i++) {
			Page target = pages[i];
			MinerTabButton tab = new MinerTabButton(
					tabsX,
					y,
					widths[i],
					TAB_HEIGHT,
					labels[i],
					this.font,
					() -> this.page == target,
					() -> switchPage(target));
			tab.active = !this.saving;
			this.addRenderableWidget(tab);
			tabsX += widths[i] + gap;
		}
	}

	private void initBasicPage() {
		int gap = 4;
		int card1Height = Math.min(48, this.content.height());
		int card2Height = Math.max(0, this.content.height() - card1Height - gap);
		this.basicCard1 = new Rect(this.content.x(), this.content.y(), this.content.width(), card1Height);
		this.basicCard2 = new Rect(
				this.content.x(),
				this.basicCard1.bottom() + gap,
				this.content.width(),
				card2Height);

		int toggleWidth = 48;
		int toggleHeight = 18;
		int globalX = this.basicCard1.right() - 10 - toggleWidth;
		int globalY = this.basicCard1.y() + (this.basicCard1.height() - toggleHeight) / 2;
		this.globalButton = Button.builder(toggleMessage(this.globalEnabled), button -> {
					this.globalEnabled = !this.globalEnabled;
					updateGlobalButton();
					markFormEdited();
				})
				.bounds(globalX, globalY, toggleWidth, toggleHeight)
				.build();
		this.globalButton.active = isEditingNow();
		this.addRenderableWidget(this.globalButton);

		int fieldWidth = 48;
		int rowToggleWidth = 48;
		int rightPad = 10;
		int columnGap = 8;
		int fieldX = this.basicCard2.right() - rightPad - fieldWidth;
		int rowToggleX = fieldX - columnGap - rowToggleWidth;
		int rowStartY = this.basicCard2.y() + 43;
		int rowHeight = 19;

		for (int i = 0; i < MODE_COUNT; i++) {
			int index = i;
			int rowY = rowStartY + index * rowHeight;
			Button modeButton = Button.builder(toggleMessage(this.modeEnabled[index]), button -> {
						this.modeEnabled[index] = !this.modeEnabled[index];
						updateModeButton(index);
						markFormEdited();
					})
					.bounds(rowToggleX, rowY, rowToggleWidth, toggleHeight)
					.build();
			modeButton.active = isEditingNow();
			this.modeButtons[index] = this.addRenderableWidget(modeButton);

			EditBox field = new EditBox(
					this.font,
					fieldX,
					rowY,
					fieldWidth,
					toggleHeight,
					Component.translatable("gui.miner.max_blocks"));
			field.setMaxLength(10);
			field.setHint(Component.literal("0"));
			field.setValue(this.maxBlocksDraft[index]);
			field.setResponder(value -> {
				this.maxBlocksDraft[index] = value;
				markFormEdited();
			});
			field.setEditable(isEditingNow());
			field.active = isEditingNow();
			this.maxBlocksFields[index] = this.addRenderableWidget(field);
		}
	}

	private void initWhitelistPage() {
		if (this.catalog == null) {
			this.catalog = new MinerBlockCatalog(this.minecraft);
		}
		if (this.rules == null) {
			this.rules = WhitelistRules.compile(this.whitelistEntries, this.excludedEntries, false);
		}

		this.whitelistCard = new Rect(this.content.x(), this.content.y(), this.content.width(), this.content.height());
		this.whitelistInnerX = this.whitelistCard.x() + 6;
		this.whitelistInnerWidth = Math.max(40, this.whitelistCard.width() - 12);
		int innerY = this.whitelistCard.y() + 6;

		MinerTool[] tools = MinerTool.values();
		int gap = 2;
		int toolTabWidth = Math.max(24, (this.whitelistInnerWidth - gap * (tools.length - 1)) / tools.length);
		for (int i = 0; i < tools.length; i++) {
			MinerTool tool = tools[i];
			MinerTabButton tab = new MinerTabButton(
					this.whitelistInnerX + i * (toolTabWidth + gap),
					innerY,
					toolTabWidth,
					TAB_HEIGHT,
					tool.label(),
					this.font,
					() -> this.selectedTool == tool,
					() -> selectTool(tool));
			tab.active = !this.saving;
			this.addRenderableWidget(tab);
		}

		this.searchRowY = innerY + TAB_HEIGHT + 4;
		Component previousLabel = Component.translatable("gui.miner.page.previous");
		Component nextLabel = Component.translatable("gui.miner.page.next");
		int previousWidth = Math.max(38, this.font.width(previousLabel) + 12);
		int nextWidth = Math.max(38, this.font.width(nextLabel) + 12);
		this.pageIndicatorWidth = 44;
		int navigationWidth = previousWidth + 4 + this.pageIndicatorWidth + 4 + nextWidth;
		int searchWidth = Math.max(60, this.whitelistInnerWidth - navigationWidth - 6);
		int nextX = this.whitelistInnerX + this.whitelistInnerWidth - nextWidth;
		this.pageIndicatorX = nextX - 4 - this.pageIndicatorWidth;
		int previousX = this.pageIndicatorX - 4 - previousWidth;

		EditBox search = new EditBox(
				this.font,
				this.whitelistInnerX,
				this.searchRowY,
				searchWidth,
				BUTTON_HEIGHT,
				Component.translatable("gui.miner.whitelist"));
		search.setMaxLength(MAX_SEARCH_LENGTH);
		search.setHint(Component.translatable("gui.miner.search.placeholder"));
		search.setValue(this.searchQuery);
		search.setResponder(this::onSearchChanged);
		search.setEditable(!this.saving);
		this.searchBox = this.addRenderableWidget(search);

		this.previousPageButton = Button.builder(previousLabel, button -> changeToolPage(-1))
				.bounds(previousX, this.searchRowY, previousWidth, BUTTON_HEIGHT)
				.build();
		this.addRenderableWidget(this.previousPageButton);

		this.nextPageButton = Button.builder(nextLabel, button -> changeToolPage(1))
				.bounds(nextX, this.searchRowY, nextWidth, BUTTON_HEIGHT)
				.build();
		this.addRenderableWidget(this.nextPageButton);

		this.legendY = this.searchRowY + BUTTON_HEIGHT + 4;
		int gridTop = this.legendY + this.font.lineHeight + 3;
		int gridBottom = this.whitelistCard.bottom() - 6;
		int gridHeight = Math.max(0, gridBottom - gridTop);
		int columns = Math.max(1, (this.whitelistInnerWidth + CELL_GAP) / (CELL_SIZE + CELL_GAP));
		int rows = Math.max(1, (gridHeight + CELL_GAP) / (CELL_SIZE + CELL_GAP));
		int cellCount = columns * rows;
		this.blockCells = new BlockCell[cellCount];
		for (int i = 0; i < cellCount; i++) {
			int column = i % columns;
			int row = i / columns;
			BlockCell cell = new BlockCell(
					this,
					this.font,
					this.whitelistInnerX + column * (CELL_SIZE + CELL_GAP),
					gridTop + row * (CELL_SIZE + CELL_GAP),
					CELL_SIZE);
			this.blockCells[i] = this.addRenderableWidget(cell);
		}
		this.gridRect = new Rect(
				this.whitelistInnerX,
				gridTop,
				this.whitelistInnerWidth,
				Math.max(gridHeight, this.font.lineHeight));
		refreshBlockCells();
	}

	private void initAdvancedPage() {
		int gap = 4;
		int leftWidth = Math.max(40, (this.content.width() - gap) / 2);
		int rightWidth = Math.max(40, this.content.width() - leftWidth - gap);
		this.advancedCard1 = new Rect(this.content.x(), this.content.y(), leftWidth, this.content.height());
		this.advancedCard2 = new Rect(
				this.content.x() + leftWidth + gap,
				this.content.y(),
				rightWidth,
				this.content.height());

		createAdvancedBox(this.advancedCard1, true);
		createAdvancedBox(this.advancedCard2, false);
	}

	private void createAdvancedBox(Rect card, boolean whitelist) {
		int padding = 6;
		int boxY = card.y() + this.font.lineHeight * 2 + 11;
		int boxHeight = Math.max(20, card.bottom() - padding - boxY);
		int boxWidth = Math.max(20, card.width() - padding * 2);
		MultiLineEditBox box = MultiLineEditBox.builder()
				.setX(card.x() + padding)
				.setY(boxY)
				.setPlaceholder(Component.translatable(
						whitelist ? "gui.miner.whitelist.placeholder" : "gui.miner.excluded.placeholder"))
				.setTextShadow(false)
				.setShowBackground(true)
				.setShowDecorations(true)
				.build(
						this.font,
						boxWidth,
						boxHeight,
						Component.translatable(whitelist ? "gui.miner.whitelist" : "gui.miner.excluded"));
		box.setCharacterLimit(MAX_TEXT_CHARS);
		box.setLineLimit(MAX_TEXT_LINES);
		box.setValue(String.join("\n", whitelist ? this.whitelistEntries : this.excludedEntries));
		if (isEditingNow()) {
			if (whitelist) {
				box.setValueListener(value -> {
					if (this.updatingWidgets) {
						return;
					}
					this.whitelistEntries = parseEntries(value);
					markFormEdited();
				});
			} else {
				box.setValueListener(value -> {
					if (this.updatingWidgets) {
						return;
					}
					this.excludedEntries = parseEntries(value);
					markFormEdited();
				});
			}
		}
		box.active = isEditingNow();
		if (whitelist) {
			this.whitelistBox = this.addRenderableWidget(box);
		} else {
			this.excludedBox = this.addRenderableWidget(box);
		}
	}

	private void addFooterWidgets() {
		Component closeLabel = Component.translatable("gui.miner.close");
		Component saveLabel = Component.translatable(this.saving ? "gui.miner.saving" : "gui.miner.save");
		int closeWidth = Math.max(46, this.font.width(closeLabel) + 14);
		int saveWidth = Math.max(54, this.font.width(saveLabel) + 14);
		int closeX = this.panel.right() - 4 - closeWidth;
		int saveX = closeX - 4 - saveWidth;
		this.footerStatusWidth = Math.max(0, saveX - 4 - (this.panel.x() + 4));

		this.saveButton = this.addRenderableWidget(Button.builder(
						Component.translatable("gui.miner.save"),
						button -> save(false, false))
				.bounds(saveX, this.footerY, saveWidth, BUTTON_HEIGHT)
				.build());
		this.saveButton.active = false;

		this.closeButton = this.addRenderableWidget(Button.builder(closeLabel, button -> onClose())
				.bounds(closeX, this.footerY, closeWidth, BUTTON_HEIGHT)
				.build());
		this.closeButton.active = !this.saving;
	}

	private void updateSaveButtonState() {
		if (this.saveButton != null) {
			this.saveButton.active = this.isEditingNow() && this.isDirty();
			this.saveButton.setMessage(Component.translatable(this.saving ? "gui.miner.saving" : "gui.miner.save"));
		}
		if (this.closeButton != null) {
			this.closeButton.active = !this.saving;
		}
	}

	private boolean editable() {
		return this.canEdit && this.parsed;
	}

	boolean isEditingNow() {
		return this.editable() && !this.saving;
	}

	private boolean isDirty() {
		if (this.baseline == null) {
			return false;
		}
		if (this.globalEnabled != this.baseline.enabled()) {
			return true;
		}
		for (int i = 0; i < MODE_COUNT; i++) {
			GameType type = MinerConfig.MODE_ORDER.get(i);
			ModeSettings saved = this.baseline.mode(type);
			if (this.modeEnabled[i] != saved.enabled()) {
				return true;
			}
			if (!currentMaxBlocks(i).trim().equals(Integer.toString(saved.maxBlocks()))) {
				return true;
			}
		}
		return !this.whitelistEntries.equals(this.baseline.whitelist())
				|| !this.excludedEntries.equals(this.baseline.excludedBlocks());
	}

	private String currentMaxBlocks(int index) {
		if (this.maxBlocksFields[index] != null) {
			return this.maxBlocksFields[index].getValue();
		}
		return this.maxBlocksDraft[index] == null ? "" : this.maxBlocksDraft[index];
	}

	private void markFormEdited() {
		if (this.updatingWidgets) {
			return;
		}
		if (this.statusColor == MinerTheme.SUCCESS) {
			this.status = Component.empty();
			this.statusColor = MinerTheme.TEXT;
		}
		updateSaveButtonState();
	}

	private void syncFromWidgets() {
		for (int i = 0; i < MODE_COUNT; i++) {
			if (this.maxBlocksFields[i] != null) {
				this.maxBlocksDraft[i] = this.maxBlocksFields[i].getValue();
			}
		}
		if (this.whitelistBox != null) {
			this.whitelistEntries = parseEntries(this.whitelistBox.getValue());
		}
		if (this.excludedBox != null) {
			this.excludedEntries = parseEntries(this.excludedBox.getValue());
		}
	}

	private static List<String> parseEntries(String text) {
		List<String> result = new ArrayList<>();
		if (text == null) {
			return result;
		}
		for (String line : text.split("\\R")) {
			String entry = line.trim();
			if (!entry.isEmpty()) {
				result.add(entry);
			}
		}
		return result;
	}

	private void switchPage(Page target) {
		if (this.saving || target == this.page) {
			return;
		}
		this.syncFromWidgets();
		if (target == Page.WHITELIST) {
			WhitelistRules compiled = WhitelistRules.compile(
					this.whitelistEntries,
					this.excludedEntries,
					false);
			if (compiled.hasInvalidEntries() || compiled.hasInvalidExcludedEntries()) {
				setStatus(Component.translatable("gui.miner.error.invalid_entries"), MinerTheme.ERROR);
				return;
			}
			this.rules = compiled;
		}
		this.page = target;
		this.rebuildWidgets();
	}

	private void selectTool(MinerTool tool) {
		if (this.saving || tool == this.selectedTool) {
			return;
		}
		this.selectedTool = tool;
		this.toolPage = 0;
		refreshBlockCells();
	}

	private void onSearchChanged(String query) {
		if (this.saving) {
			return;
		}
		this.searchQuery = query == null ? "" : query;
		this.toolPage = 0;
		refreshBlockCells();
	}

	private void changeToolPage(int delta) {
		if (this.saving) {
			return;
		}
		this.toolPage += delta;
		refreshBlockCells();
	}

	private void refreshBlockCells() {
		if (this.page != Page.WHITELIST || this.blockCells == null) {
			return;
		}
		if (this.catalog == null) {
			this.catalog = new MinerBlockCatalog(this.minecraft);
		}
		List<MinerBlockCatalog.Entry> all = this.catalog.entries(this.selectedTool);
		List<MinerBlockCatalog.Entry> filtered = filterEntries(all, searchTokens(this.searchQuery));
		int pageSize = this.blockCells.length;
		int pages = Math.max(1, (filtered.size() + pageSize - 1) / pageSize);
		this.toolPage = Math.max(0, Math.min(this.toolPage, pages - 1));
		int start = this.toolPage * pageSize;
		for (int i = 0; i < pageSize; i++) {
			int index = start + i;
			this.blockCells[i].setEntry(index < filtered.size() ? filtered.get(index) : null);
		}

		this.totalCount = all.size();
		this.filteredCount = filtered.size();
		this.pageCount = pages;
		int enabled = 0;
		if (this.rules != null) {
			for (MinerBlockCatalog.Entry entry : all) {
				if (this.rules.matches(entry.block().defaultBlockState())) {
					enabled++;
				}
			}
		}
		this.enabledCount = enabled;

		if (this.previousPageButton != null) {
			this.previousPageButton.active = !this.saving && this.toolPage > 0;
		}
		if (this.nextPageButton != null) {
			this.nextPageButton.active = !this.saving && this.toolPage + 1 < pages;
		}
	}

	private static List<MinerBlockCatalog.Entry> filterEntries(
			List<MinerBlockCatalog.Entry> entries,
			List<String> tokens) {
		if (tokens.isEmpty()) {
			return entries;
		}
		List<MinerBlockCatalog.Entry> filtered = new ArrayList<>();
		for (MinerBlockCatalog.Entry entry : entries) {
			if (entry.matches(tokens)) {
				filtered.add(entry);
			}
		}
		return filtered;
	}

	private static List<String> searchTokens(String query) {
		if (query == null || query.isBlank()) {
			return List.of();
		}
		return List.of(query.trim().toLowerCase(Locale.ROOT).split("\\s+"));
	}

	boolean isBlockEnabled(Block block) {
		return this.rules != null && this.rules.matches(block.defaultBlockState());
	}

	boolean isBlockExcluded(Block block) {
		return this.rules != null && this.rules.isExcluded(block);
	}

	void toggleBlock(Block block) {
		if (!this.isEditingNow()) {
			return;
		}
		Identifier id = BuiltInRegistries.BLOCK.getKey(block);
		if (id == null) {
			return;
		}
		BlockState state = block.defaultBlockState();
		boolean enabled = this.isBlockEnabled(block);
		if (enabled) {
			removeDirectBlock(this.whitelistEntries, id);
			WhitelistRules base = WhitelistRules.compile(this.whitelistEntries, List.of(), false);
			if (base.matchesWhitelist(state)) {
				addExcludedBlock(id);
			} else {
				removeExcludedBlock(id);
			}
		} else {
			removeExcludedBlock(id);
			WhitelistRules base = WhitelistRules.compile(this.whitelistEntries, List.of(), false);
			if (!base.matchesWhitelist(state)) {
				this.whitelistEntries.add(id.toString());
			}
		}
		WhitelistRules updated = WhitelistRules.compile(
				this.whitelistEntries,
				this.excludedEntries,
				false);
		if (updated.hasInvalidEntries() || updated.hasInvalidExcludedEntries()) {
			setStatus(Component.translatable("gui.miner.error.invalid_entries"), MinerTheme.ERROR);
			return;
		}
		this.rules = updated;
		refreshBlockCells();
		markFormEdited();
	}

	private static void removeDirectBlock(List<String> entries, Identifier id) {
		entries.removeIf(entry -> isDirectEntryFor(entry, id));
	}

	private static boolean isDirectEntryFor(String entry, Identifier id) {
		if (entry == null) {
			return false;
		}
		String trimmed = entry.trim();
		if (trimmed.isEmpty() || trimmed.charAt(0) == '#') {
			return false;
		}
		Identifier parsed = Identifier.tryParse(trimmed);
		return id.equals(parsed);
	}

	private void addExcludedBlock(Identifier id) {
		if (!containsBlockEntry(this.excludedEntries, id)) {
			this.excludedEntries.add(id.toString());
		}
	}

	private void removeExcludedBlock(Identifier id) {
		this.excludedEntries.removeIf(entry -> isDirectEntryFor(entry, id));
	}

	private static boolean containsBlockEntry(List<String> entries, Identifier id) {
		for (String entry : entries) {
			if (isDirectEntryFor(entry, id)) {
				return true;
			}
		}
		return false;
	}

	Tooltip blockTooltip(MinerBlockCatalog.Entry entry) {
		boolean enabled = isBlockEnabled(entry.block());
		boolean excluded = isBlockExcluded(entry.block());
		String stateKey = enabled
				? "gui.miner.block.state.enabled"
				: excluded ? "gui.miner.block.state.excluded" : "gui.miner.block.state.disabled";
		String actionKey = !this.isEditingNow()
				? "gui.miner.block.action.read_only"
				: enabled ? "gui.miner.block.action.disable" : "gui.miner.block.action.enable";
		// Tooltip.create(Component, Component) treats its second argument as
		// narration in 26.4.1, so all visible lines must live in one component.
		MutableComponent body = Component.empty()
				.append(entry.block().getName().withStyle(ChatFormatting.WHITE))
				.append(Component.literal("\n"))
				.append(Component.literal(entry.idText()).withStyle(ChatFormatting.GRAY))
				.append(Component.literal("\n"))
				.append(Component.translatable(stateKey))
				.append(Component.literal("\n"))
				.append(Component.translatable(actionKey).withStyle(ChatFormatting.GRAY))
				.append(Component.literal("\n"))
				.append(Component.translatable("gui.miner.block.tooltip.shared").withStyle(ChatFormatting.DARK_GRAY));
		return Tooltip.create(body);
	}

	private void save(boolean closeOnSuccess, boolean force) {
		if (!this.editable() || this.saving) {
			return;
		}
		this.closeOnSaveSuccess = false;
		this.syncFromWidgets();

		int[] limits = new int[MODE_COUNT];
		for (int i = 0; i < MODE_COUNT; i++) {
			String raw = this.maxBlocksDraft[i] == null ? "" : this.maxBlocksDraft[i].trim();
			try {
				int value = Integer.parseInt(raw);
				if (value < 0) {
					throw new NumberFormatException();
				}
				limits[i] = value;
			} catch (NumberFormatException e) {
				setStatus(Component.translatable("gui.miner.error.max_blocks"), MinerTheme.ERROR);
				return;
			}
		}

		WhitelistRules compiled = WhitelistRules.compile(
				this.whitelistEntries,
				this.excludedEntries,
				false);
		if (compiled.hasInvalidEntries() || compiled.hasInvalidExcludedEntries()) {
			setStatus(Component.translatable("gui.miner.error.invalid_entries"), MinerTheme.ERROR);
			return;
		}

		EnumMap<GameType, ModeSettings> modes = new EnumMap<>(GameType.class);
		for (int i = 0; i < MODE_COUNT; i++) {
			modes.put(MinerConfig.MODE_ORDER.get(i), new ModeSettings(this.modeEnabled[i], limits[i]));
		}
		MinerConfig config = new MinerConfig(
				this.configVersion,
				this.globalEnabled,
				Collections.unmodifiableMap(modes),
				List.copyOf(this.whitelistEntries),
				List.copyOf(this.excludedEntries));

		if (this.minecraft == null
				|| this.minecraft.getConnection() == null
				|| !ClientPlayNetworking.canSend(ConfigSaveRequestPayload.TYPE)) {
			setStatus(Component.translatable("gui.miner.error.connection"), MinerTheme.ERROR);
			return;
		}

		this.rules = compiled;
		this.pendingSaveConfig = config;
		this.closeOnSaveSuccess = closeOnSuccess;
		this.saving = true;
		setStatus(Component.translatable("gui.miner.saving"), MinerTheme.HINT);
		this.rebuildWidgets();
		try {
			ClientPlayNetworking.send(new ConfigSaveRequestPayload(
					MinerConfigCodec.toJson(config),
					this.baseRevision,
					force));
		} catch (RuntimeException e) {
			this.saving = false;
			this.closeOnSaveSuccess = false;
			this.pendingSaveConfig = null;
			setStatus(Component.translatable("gui.miner.error.connection"), MinerTheme.ERROR);
			this.rebuildWidgets();
		}
	}

	public void onSaveResult(ConfigSaveResultPayload payload) {
		if (!this.saving) {
			return;
		}
		this.saving = false;
		MinerConfig submitted = this.pendingSaveConfig;
		this.pendingSaveConfig = null;
		boolean closeAfterSuccess = this.closeOnSaveSuccess;
		this.closeOnSaveSuccess = false;

		if (payload.conflict()) {
			setStatus(messageFromPayload(payload), MinerTheme.ERROR);
			this.rebuildWidgets();
			if (payload.latestConfigJson() != null && !payload.latestConfigJson().isEmpty()) {
				openConflictDialog(payload);
			}
			return;
		}

		if (payload.success()) {
			this.baseRevision = payload.revision();
			if (submitted != null) {
				this.baseline = submitted;
				this.whitelistEntries = new ArrayList<>(submitted.whitelist());
				this.excludedEntries = new ArrayList<>(submitted.excludedBlocks());
				for (int i = 0; i < MODE_COUNT; i++) {
					this.maxBlocksDraft[i] = Integer.toString(
							submitted.mode(MinerConfig.MODE_ORDER.get(i)).maxBlocks());
				}
			}
			setStatus(messageFromPayload(payload), MinerTheme.SUCCESS);
			if (closeAfterSuccess) {
				super.onClose();
				return;
			}
			this.rebuildWidgets();
			return;
		}

		setStatus(messageFromPayload(payload), MinerTheme.ERROR);
		this.rebuildWidgets();
	}

	private void openUnsavedDialog() {
		if (this.minecraft == null) {
			return;
		}
		List<MinerModalScreen.Option> options = List.of(
				new MinerModalScreen.Option(
						Component.translatable("gui.miner.close_confirm.save_close"),
						() -> {
							if (this.minecraft != null) {
								this.minecraft.setScreenAndShow(this);
								save(true, false);
							}
						}),
				new MinerModalScreen.Option(
						Component.translatable("gui.miner.close_confirm.discard"),
						() -> {
							if (this.minecraft != null) {
								this.minecraft.setScreenAndShow(null);
							}
						}),
				new MinerModalScreen.Option(
						Component.translatable("gui.miner.close_confirm.cancel"),
						() -> {
							if (this.minecraft != null) {
								this.minecraft.setScreenAndShow(this);
							}
						}));
		this.minecraft.setScreenAndShow(new MinerModalScreen(
				this,
				Component.translatable("gui.miner.close_confirm.title"),
				List.of(Component.translatable("gui.miner.close_confirm.message")),
				options));
	}

	private void openConflictDialog(ConfigSaveResultPayload payload) {
		if (this.minecraft == null) {
			return;
		}
		String latestJson = payload.latestConfigJson();
		long latestRevision = payload.revision();
		List<MinerModalScreen.Option> options = new ArrayList<>();
		if (latestJson != null && !latestJson.isEmpty()) {
			options.add(new MinerModalScreen.Option(
					Component.translatable("gui.miner.conflict.reload"),
					() -> {
						if (this.minecraft != null) {
							this.minecraft.setScreenAndShow(new MinerConfigScreen(
									latestJson,
									this.canEdit,
									latestRevision,
									this.page));
						}
					}));
		}
		options.add(new MinerModalScreen.Option(
				Component.translatable("gui.miner.conflict.overwrite"),
				() -> {
					if (this.minecraft != null) {
						this.minecraft.setScreenAndShow(this);
						save(false, true);
					}
				}));
		options.add(new MinerModalScreen.Option(
				Component.translatable("gui.miner.conflict.cancel"),
				() -> {
					if (this.minecraft != null) {
						this.minecraft.setScreenAndShow(this);
					}
				}));
		this.minecraft.setScreenAndShow(new MinerModalScreen(
				this,
				Component.translatable("gui.miner.conflict.title"),
				List.of(Component.translatable("gui.miner.conflict.message")),
				options));
	}

	@Override
	public void onClose() {
		if (this.saving) {
			return;
		}
		this.syncFromWidgets();
		if (this.editable() && this.isDirty()) {
			openUnsavedDialog();
			return;
		}
		super.onClose();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor extractor) {
		drawBackdrop(extractor);
		super.extractRenderState(extractor);
		drawHeader(extractor);
		switch (this.page) {
			case BASIC -> drawBasicForeground(extractor);
			case WHITELIST -> drawWhitelistForeground(extractor);
			case ADVANCED -> drawAdvancedForeground(extractor);
		}
		drawFooter(extractor);
	}

	private void drawBackdrop(GuiGraphicsExtractor extractor) {
		extractor.fill(0, 0, this.width, this.height, MinerTheme.OVERLAY);
		drawBox(extractor, this.panel, MinerTheme.PANEL, MinerTheme.PANEL_BORDER);
		switch (this.page) {
			case BASIC -> {
				if (this.basicCard1 != null) {
					drawBox(extractor, this.basicCard1, MinerTheme.CARD, MinerTheme.CARD_BORDER);
				}
				if (this.basicCard2 != null) {
					drawBox(extractor, this.basicCard2, MinerTheme.CARD, MinerTheme.CARD_BORDER);
				}
			}
			case WHITELIST -> {
				if (this.whitelistCard != null) {
					drawBox(extractor, this.whitelistCard, MinerTheme.CARD, MinerTheme.CARD_BORDER);
				}
			}
			case ADVANCED -> {
				if (this.advancedCard1 != null) {
					drawBox(extractor, this.advancedCard1, MinerTheme.CARD, MinerTheme.CARD_BORDER);
				}
				if (this.advancedCard2 != null) {
					drawBox(extractor, this.advancedCard2, MinerTheme.CARD, MinerTheme.CARD_BORDER);
				}
			}
		}
		extractor.fill(
				this.panel.x() + 4,
				this.footerY - 3,
				this.panel.right() - 4,
				this.footerY - 2,
				MinerTheme.PANEL_BORDER);
	}

	private void drawHeader(GuiGraphicsExtractor extractor) {
		if (this.headerTitleWidth <= 0) {
			return;
		}
		drawFittedText(extractor, this.title, this.headerTitleX, this.headerTitleY, this.headerTitleWidth, MinerTheme.TEXT);
	}

	private void drawBasicForeground(GuiGraphicsExtractor extractor) {
		if (this.basicCard1 != null) {
			int x = this.basicCard1.x() + 10;
			drawFittedText(
					extractor,
					Component.translatable("gui.miner.basic.global_title"),
					x,
					this.basicCard1.y() + 6,
					this.basicCard1.width() - 20,
					MinerTheme.TEXT);
			int descriptionWidth = this.globalButton != null
					? Math.max(0, this.globalButton.getX() - 8 - x)
					: this.basicCard1.width() - 20;
			drawFittedText(
					extractor,
					Component.translatable("gui.miner.basic.global_desc"),
					x,
					this.basicCard1.y() + 17,
					descriptionWidth,
					MinerTheme.HINT);
		}

		if (this.basicCard2 == null) {
			return;
		}
		int x = this.basicCard2.x() + 10;
		drawFittedText(
				extractor,
				Component.translatable("gui.miner.basic.modes_title"),
				x,
				this.basicCard2.y() + 6,
				this.basicCard2.width() - 20,
				MinerTheme.TEXT);
		drawFittedText(
				extractor,
				Component.translatable("gui.miner.basic.modes_desc"),
				x,
				this.basicCard2.y() + 17,
				this.basicCard2.width() - 20,
				MinerTheme.HINT);

		if (this.modeButtons[0] == null || this.maxBlocksFields[0] == null) {
			return;
		}
		int headerY = this.modeButtons[0].getY() - 11;
		extractor.text(
				this.font,
				Component.translatable("gui.miner.mode"),
				x,
				headerY,
				MinerTheme.HINT);
		extractor.centeredText(
				this.font,
				Component.translatable("gui.miner.enabled"),
				this.modeButtons[0].getX() + this.modeButtons[0].getWidth() / 2,
				headerY,
				MinerTheme.HINT);
		extractor.centeredText(
				this.font,
				Component.translatable("gui.miner.max_blocks"),
				this.maxBlocksFields[0].getX() + this.maxBlocksFields[0].getWidth() / 2,
				headerY,
				MinerTheme.HINT);

		for (int i = 0; i < MODE_COUNT; i++) {
			if (this.modeButtons[i] == null) {
				continue;
			}
			int rowY = this.modeButtons[i].getY() + (BUTTON_HEIGHT - this.font.lineHeight) / 2;
			extractor.text(this.font, modeLabel(MinerConfig.MODE_ORDER.get(i)), x, rowY, MinerTheme.TEXT);
		}
	}

	private void drawWhitelistForeground(GuiGraphicsExtractor extractor) {
		if (this.whitelistCard == null) {
			return;
		}
		Component counts = Component.translatable("gui.miner.whitelist.counts", this.enabledCount, this.totalCount);
		int countsWidth = this.font.width(counts);
		int countsX = this.whitelistInnerX + this.whitelistInnerWidth - countsWidth;
		if (this.legendY >= 0) {
			int legendWidth = Math.max(0, this.whitelistInnerWidth - countsWidth - 10);
			drawFittedText(
					extractor,
					Component.translatable("gui.miner.whitelist.legend"),
					this.whitelistInnerX,
					this.legendY,
					legendWidth,
					MinerTheme.HINT);
			extractor.text(this.font, counts, countsX, this.legendY, MinerTheme.MUTED);
		}

		if (this.previousPageButton != null) {
			Component indicator = Component.translatable(
					"gui.miner.page.indicator",
					this.toolPage + 1,
					this.pageCount);
			extractor.centeredText(
					this.font,
					indicator,
					this.pageIndicatorX + this.pageIndicatorWidth / 2,
					this.previousPageButton.getY() + (BUTTON_HEIGHT - this.font.lineHeight) / 2,
					MinerTheme.MUTED);
		}

		if (this.filteredCount == 0 && this.gridRect != null) {
			Component message = this.searchQuery == null || this.searchQuery.isBlank()
					? Component.translatable("gui.miner.whitelist.empty")
					: Component.translatable("gui.miner.whitelist.no_matches");
			extractor.centeredText(
					this.font,
					message,
					this.gridRect.x() + this.gridRect.width() / 2,
					this.gridRect.y() + Math.max(0, (this.gridRect.height() - this.font.lineHeight) / 2),
					MinerTheme.HINT);
		}
	}

	private void drawAdvancedForeground(GuiGraphicsExtractor extractor) {
		if (this.advancedCard1 != null) {
			drawAdvancedCardLabels(extractor, this.advancedCard1, true);
		}
		if (this.advancedCard2 != null) {
			drawAdvancedCardLabels(extractor, this.advancedCard2, false);
		}
	}

	private void drawAdvancedCardLabels(GuiGraphicsExtractor extractor, Rect card, boolean whitelist) {
		int x = card.x() + 8;
		drawFittedText(
				extractor,
				Component.translatable(whitelist ? "gui.miner.advanced.whitelist_title" : "gui.miner.advanced.excluded_title"),
				x,
				card.y() + 6,
				card.width() - 16,
				MinerTheme.TEXT);
		drawFittedText(
				extractor,
				Component.translatable(whitelist ? "gui.miner.advanced.whitelist_hint" : "gui.miner.advanced.excluded_hint"),
				x,
				card.y() + 17,
				card.width() - 16,
				MinerTheme.HINT);
	}

	private void drawFooter(GuiGraphicsExtractor extractor) {
		if (this.status == null || this.status.getString().isEmpty() || this.footerStatusWidth <= 0) {
			return;
		}
		int y = this.footerY + (BUTTON_HEIGHT - this.font.lineHeight) / 2;
		drawFittedText(extractor, this.status, this.panel.x() + 4, y, this.footerStatusWidth, this.statusColor);
	}

	private void drawFittedText(
			GuiGraphicsExtractor extractor,
			Component text,
			int x,
			int y,
			int maxWidth,
			int color) {
		if (maxWidth <= 0 || text == null) {
			return;
		}
		List<FormattedCharSequence> lines = this.font.split(text, maxWidth);
		if (!lines.isEmpty()) {
			extractor.text(this.font, lines.get(0), x, y, color);
		}
	}

	private static void drawBox(GuiGraphicsExtractor extractor, Rect rect, int fill, int border) {
		if (rect.width() <= 0 || rect.height() <= 0) {
			return;
		}
		extractor.fill(rect.x(), rect.y(), rect.right(), rect.bottom(), border);
		if (rect.width() > 2 && rect.height() > 2) {
			extractor.fill(rect.x() + 1, rect.y() + 1, rect.right() - 1, rect.bottom() - 1, fill);
		}
	}

	private void setStatus(Component message, int color) {
		this.status = message == null ? Component.empty() : message;
		this.statusColor = color;
	}

	private void updateGlobalButton() {
		if (this.globalButton != null) {
			this.globalButton.setMessage(toggleMessage(this.globalEnabled));
		}
	}

	private void updateModeButton(int index) {
		if (this.modeButtons[index] != null) {
			this.modeButtons[index].setMessage(toggleMessage(this.modeEnabled[index]));
		}
	}

	private static Component toggleMessage(boolean enabled) {
		return Component.translatable(enabled ? "gui.miner.enabled.on" : "gui.miner.enabled.off");
	}

	private static Component pageLabel(Page page) {
		return Component.translatable(switch (page) {
			case BASIC -> "gui.miner.page.basic";
			case WHITELIST -> "gui.miner.page.whitelist";
			case ADVANCED -> "gui.miner.page.advanced";
		});
	}

	private static Component modeLabel(GameType type) {
		return Component.translatable("gui.miner.mode." + type.name().toLowerCase(Locale.ROOT));
	}

	private static Component messageFromPayload(ConfigSaveResultPayload payload) {
		String detail = payload.detail() == null ? "" : payload.detail();
		return detail.isEmpty()
				? Component.translatable(payload.messageKey())
				: Component.translatable(payload.messageKey(), shorten(detail, 48));
	}

	private static String errorMessage(Throwable error) {
		return error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName();
	}

	private static String shorten(String value, int maxChars) {
		if (value == null) {
			return "";
		}
		String singleLine = value.replaceAll("\\s+", " ").trim();
		if (singleLine.length() <= maxChars) {
			return singleLine;
		}
		return singleLine.substring(0, Math.max(0, maxChars - 3)) + "...";
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
