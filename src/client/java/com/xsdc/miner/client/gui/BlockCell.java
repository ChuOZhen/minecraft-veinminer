package com.xsdc.miner.client.gui;

import java.time.Duration;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;

/**
 * A single block icon in the whitelist grid. Clicking toggles the block's
 * effective insertion in the whitelist.
 */
@Environment(EnvType.CLIENT)
final class BlockCell extends AbstractWidget {
	private static final int ICON_SIZE = 16;

	private final MinerConfigScreen screen;
	private final Font font;
	private MinerBlockCatalog.Entry entry;

	BlockCell(MinerConfigScreen screen, Font font, int x, int y, int size) {
		super(x, y, size, size, Component.empty());
		this.screen = screen;
		this.font = font;
		this.active = false;
		this.visible = false;
		this.setTooltipDelay(Duration.ofMillis(200));
	}

	void setEntry(MinerBlockCatalog.Entry entry) {
		this.entry = entry;
		if (entry == null) {
			this.setVisible(false);
			this.active = false;
			this.setMessage(Component.empty());
			return;
		}
		this.setVisible(true);
		this.setMessage(entry.block().getName());
		this.refreshState();
	}

	void refreshState() {
		if (this.entry == null) {
			this.active = false;
			return;
		}
		this.active = this.screen.isEditingNow();
		this.setTooltip(this.screen.blockTooltip(this.entry));
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean playSound) {
		if (this.entry != null) {
			this.screen.toggleBlock(this.entry.block());
		}
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor extractor) {
		if (this.entry == null) {
			return;
		}

		Block block = this.entry.block();
		boolean enabled = this.screen.isBlockEnabled(block);
		boolean excluded = this.screen.isBlockExcluded(block);
		boolean hovered = this.active && this.isHovered();
		int background = enabled
				? MinerTheme.CELL_ENABLED_BACKGROUND
				: MinerTheme.CELL_DISABLED_BACKGROUND;
		int border = hovered
				? MinerTheme.CELL_HOVER_BORDER
				: enabled
						? MinerTheme.CELL_ENABLED_BORDER
						: excluded ? MinerTheme.CELL_EXCLUDED_BORDER : MinerTheme.CELL_DISABLED_BORDER;

		extractor.fill(this.getX(), this.getY(), this.getRight(), this.getBottom(), background);

		if (this.entry.hasIcon()) {
			int iconX = this.getX() + (this.width - ICON_SIZE) / 2;
			int iconY = this.getY() + (this.height - ICON_SIZE) / 2;
			extractor.item(this.entry.icon(), iconX, iconY);
		} else {
			int iconX = this.getX() + (this.width - ICON_SIZE) / 2;
			int iconY = this.getY() + (this.height - ICON_SIZE) / 2;
			extractor.fill(iconX, iconY, iconX + ICON_SIZE, iconY + ICON_SIZE, 0xFF252A2E);
			extractor.centeredText(
					this.font,
					Component.literal("?"),
					iconX + ICON_SIZE / 2,
					iconY + (ICON_SIZE - this.font.lineHeight) / 2,
					MinerTheme.HINT);
		}

		if (!enabled) {
			extractor.fill(this.getX(), this.getY(), this.getRight(), this.getBottom(), MinerTheme.CELL_DIM_OVERLAY);
		}

		extractor.fill(this.getX(), this.getY(), this.getRight(), this.getY() + 1, border);
		extractor.fill(this.getX(), this.getBottom() - 1, this.getRight(), this.getBottom(), border);
		extractor.fill(this.getX(), this.getY(), this.getX() + 1, this.getBottom(), border);
		extractor.fill(this.getRight() - 1, this.getY(), this.getRight(), this.getBottom(), border);

		if (!enabled && this.getWidth() >= 18) {
			String marker = excluded ? "x" : "+";
			int markerColor = excluded ? MinerTheme.WARNING : MinerTheme.SUCCESS;
			extractor.text(
					this.font,
					marker,
					this.getRight() - 7,
					this.getY() + 1,
					markerColor);
		}
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
		this.defaultButtonNarrationText(narrationElementOutput);
	}
}
