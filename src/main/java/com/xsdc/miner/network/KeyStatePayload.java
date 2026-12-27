package com.xsdc.miner.network;

import com.xsdc.miner.Miner;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client-to-server payload telling the server whether the chain-mining key is
 * currently held.
 */
public record KeyStatePayload(boolean holding) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<KeyStatePayload> TYPE =
			new CustomPacketPayload.Type<>(Miner.id("key_state"));

	public static final StreamCodec<RegistryFriendlyByteBuf, KeyStatePayload> CODEC =
			StreamCodec.of(KeyStatePayload::write, KeyStatePayload::read);

	private static void write(RegistryFriendlyByteBuf buf, KeyStatePayload payload) {
		buf.writeBoolean(payload.holding());
	}

	private static KeyStatePayload read(RegistryFriendlyByteBuf buf) {
		return new KeyStatePayload(buf.readBoolean());
	}

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
