package com.xsdc.miner.config;

/**
 * Per-game-mode chain-mining settings.
 *
 * @param enabled   whether chain mining is enabled in this mode
 * @param maxBlocks maximum number of blocks broken by one chain, including the
 *                  first block; {@code 0} means unlimited
 */
public record ModeSettings(boolean enabled, int maxBlocks) {
}
