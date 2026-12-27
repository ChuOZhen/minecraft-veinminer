package com.xsdc.miner.client.gui;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Generic modal used for the unsaved-changes confirmation and the save
 * conflict choice. The parent screen stays alive and resumes on cancel.
 */
@Environment(EnvType.CLIENT)
final class MinerModalScreen extends Screen {
	record Option(Component label, Runnable action) {
	}

	private final Screen parent;
	private final List<Component> paragraphs;
	private final List<Option> options;
	private final List<FormattedCharSequence> lines = new ArrayList<>();

	private int panelX;
	private int panelY;
	private int panelWidth;
	private int panelHeight;
	private int messageY;

	MinerModalScreen(Screen parent, Component title, List<Component> paragraphs, List<Option> options) {
		super(title);
		this.parent = parent;
		this.paragraphs = List.copyOf(paragraphs);
		this.options = List.copyOf(options);
	}

	@Override
	protected void init() {
		super.init();
		int padding = 12;
		int buttonHeight = 20;
		int lineStep = this.font.lineHeight + 2;
		this.lines.clear();
		this.panelWidth = Math.min(400, Math.max(200, this.width - 24));
		int textWidth = this.panelWidth - padding * 2;
		for (Component paragraph : this.paragraphs) {
			this.lines.addAll(this.font.split(paragraph, textWidth));
		}
		if (this.lines.isEmpty()) {
			this.lines.add(Component.empty().getVisualOrderText());
		}

		int textHeight = this.lines.size() * lineStep - 2;
		this.panelHeight = padding + this.font.lineHeight + 6 + textHeight + 12 + buttonHeight + padding;
		this.panelHeight = Math.min(this.panelHeight, this.height - 16);
		this.panelX = (this.width - this.panelWidth) / 2;
		this.panelY = (this.height - this.panelHeight) / 2;
		this.messageY = this.panelY + padding + this.font.lineHeight + 6;

		int buttonsY = this.panelY + this.panelHeight - padding - buttonHeight;
		int innerWidth = this.panelWidth - padding * 2;
		int gap = 6;
		int count = Math.max(1, this.options.size());
		int buttonWidth = Math.max(40, (innerWidth - gap * (count - 1)) / count);
		for (int i = 0; i < this.options.size(); i++) {
			Option option = this.options.get(i);
			int x = this.panelX + padding + i * (buttonWidth + gap);
			this.addRenderableWidget(Button.builder(option.label(), button -> option.action().run())
					.bounds(x, buttonsY, buttonWidth, buttonHeight)
					.build());
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor extractor) {
		extractor.fill(0, 0, this.width, this.height, MinerTheme.OVERLAY);
		extractor.fill(
				this.panelX - 1,
				this.panelY - 1,
				this.panelX + this.panelWidth + 1,
				this.panelY + this.panelHeight + 1,
				MinerTheme.MODAL_BORDER);
		extractor.fill(
				this.panelX,
				this.panelY,
				this.panelX + this.panelWidth,
				this.panelY + this.panelHeight,
				MinerTheme.MODAL_PANEL);
		super.extractRenderState(extractor);

		extractor.centeredText(
				this.font,
				this.title,
				this.width / 2,
				this.panelY + 12,
				MinerTheme.TEXT);
		int y = this.messageY;
		for (FormattedCharSequence line : this.lines) {
			if (y + this.font.lineHeight > this.panelY + this.panelHeight - 42) {
				break;
			}
			extractor.text(this.font, line, this.panelX + 12, y, MinerTheme.MUTED);
			y += this.font.lineHeight + 2;
		}
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) {
			this.minecraft.setScreenAndShow(this.parent);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
