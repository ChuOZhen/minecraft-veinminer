package com.xsdc.miner.chain;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks which players are currently holding the chain-mining key, as reported
 * by their clients.
 */
public final class ChainKeyState {
	private static final Set<UUID> HOLDING = ConcurrentHashMap.newKeySet();

	private ChainKeyState() {
	}

	public static void setHolding(UUID playerId, boolean holding) {
		if (holding) {
			HOLDING.add(playerId);
		} else {
			HOLDING.remove(playerId);
		}
	}

	public static boolean isHolding(UUID playerId) {
		return HOLDING.contains(playerId);
	}

	public static void remove(UUID playerId) {
		HOLDING.remove(playerId);
	}

	public static void clear() {
		HOLDING.clear();
	}
}
