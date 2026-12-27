package com.xsdc.miner.network;

import com.xsdc.miner.Miner;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client-to-server request to validate and save an edited configuration. The
 * base revision protects against overwriting another operator's changes.
 */
public record ConfigSaveRequestPayload(
		String configJson,
		long baseRevision,
		boolean force) implements CustomPacketPayload {
	private static final int MAX_CONFIG_CHARS = 262_144;

	public static final CustomPacketPayload.Type<ConfigSaveRequestPayload> TYPE =
			new CustomPacketPayload.Type<>(Miner.id("save_config"));

	public static final StreamCodec<RegistryFriendlyByteBuf, ConfigSaveRequestPayload> CODEC =
			StreamCodec.of(ConfigSaveRequestPayload::write, ConfigSaveRequestPayload::read);

	private static void write(RegistryFriendlyByteBuf buf, ConfigSaveRequestPayload payload) {
		buf.writeUtf(payload.configJson(), MAX_CONFIG_CHARS);
		buf.writeLong(payload.baseRevision());
		buf.writeBoolean(payload.force());
	}

	private static ConfigSaveRequestPayload read(RegistryFriendlyByteBuf buf) {
		return new ConfigSaveRequestPayload(buf.readUtf(MAX_CONFIG_CHARS), buf.readLong(), buf.readBoolean());
	}

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
