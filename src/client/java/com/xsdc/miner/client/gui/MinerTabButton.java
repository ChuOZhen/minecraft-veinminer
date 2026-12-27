package com.xsdc.miner.client.gui;

import java.util.function.BooleanSupplier;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Compact flat tab used for the page navigation and tool selection.
 */
@Environment(EnvType.CLIENT)
final class MinerTabButton extends AbstractWidget {
	private final Font font;
	private final BooleanSupplier selected;
	private final Runnable onPress;

	MinerTabButton(
			int x,
			int y,
			int width,
			int height,
			Component message,
			Font font,
			BooleanSupplier selected,
			Runnable onPress) {
		super(x, y, width, height, message);
		this.font = font;
		this.selected = selected;
		this.onPress = onPress;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean playSound) {
		this.onPress.run();
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor extractor) {
		boolean isSelected = this.selected.getAsBoolean();
		boolean hovered = this.active && this.isHovered();
		int background = isSelected
				? MinerTheme.TAB_SELECTED
				: hovered ? MinerTheme.TAB_HOVER : MinerTheme.TAB_BACKGROUND;
		extractor.fill(this.getX(), this.getY(), this.getRight(), this.getBottom(), background);
		int topBorder = isSelected ? MinerTheme.ACCENT : MinerTheme.CARD_BORDER;
		extractor.fill(this.getX(), this.getY(), this.getRight(), this.getY() + 1, topBorder);
		if (isSelected) {
			extractor.fill(this.getX(), this.getBottom() - 1, this.getRight(), this.getBottom(), MinerTheme.ACCENT);
		}

		int color = !this.active
				? MinerTheme.DISABLED
				: isSelected ? MinerTheme.TEXT : MinerTheme.MUTED;
		extractor.centeredText(
				this.font,
				this.message,
				this.getX() + this.width / 2,
				this.getY() + (this.height - this.font.lineHeight) / 2,
				color);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
		this.defaultButtonNarrationText(narrationElementOutput);
	}
}
