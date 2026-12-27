package com.xsdc.miner.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
final class MinerTheme {
	static final int TEXT = 0xFFFFFFFF;
	static final int MUTED = 0xFFC4C4C4;
	static final int HINT = 0xFF9A9A9A;
	static final int DISABLED = 0xFF737373;
	static final int SUCCESS = 0xFF7CE38B;
	static final int WARNING = 0xFFF2C94C;
	static final int ERROR = 0xFFFF6B6B;
	static final int ACCENT = 0xFF7CC8FF;

	static final int OVERLAY = 0x99000000;
	static final int PANEL = 0xF0101215;
	static final int PANEL_BORDER = 0xFF3A424A;
	static final int CARD = 0xF0181C20;
	static final int CARD_BORDER = 0xFF303840;
	static final int SECTION_BAR = 0xFF20262C;
	static final int TAB_BACKGROUND = 0xFF171B1F;
	static final int TAB_HOVER = 0xFF262E35;
	static final int TAB_SELECTED = 0xFF2B3945;
	static final int MODAL_PANEL = 0xFF14181C;
	static final int MODAL_BORDER = 0xFF4A5560;

	static final int CELL_ENABLED_BACKGROUND = 0xFF202A32;
	static final int CELL_ENABLED_BORDER = 0xFF465B6E;
	static final int CELL_DISABLED_BACKGROUND = 0xFF15181B;
	static final int CELL_DISABLED_BORDER = 0xFF2A2F34;
	static final int CELL_EXCLUDED_BORDER = 0xFF8A6238;
	static final int CELL_HOVER_BORDER = 0xFF9ED8FF;
	static final int CELL_DIM_OVERLAY = 0xA0000000;

	private MinerTheme() {
	}
}
