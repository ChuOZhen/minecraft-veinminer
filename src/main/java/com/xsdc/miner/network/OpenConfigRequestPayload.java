package com.xsdc.miner.network;

import com.xsdc.miner.Miner;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client-to-server request for the current configuration screen snapshot.
 */
public record OpenConfigRequestPayload() implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<OpenConfigRequestPayload> TYPE =
			new CustomPacketPayload.Type<>(Miner.id("open_config"));

	public static final StreamCodec<RegistryFriendlyByteBuf, OpenConfigRequestPayload> CODEC =
			StreamCodec.unit(new OpenConfigRequestPayload());

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
