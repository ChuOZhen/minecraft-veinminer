package com.xsdc.miner.network;

import com.xsdc.miner.Miner;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server-to-client result of a configuration save attempt. {@code messageKey}
 * is a translation key and {@code detail} is appended as its format argument
 * when present. {@code revision} is the server's active revision after the
 * attempt. When {@code conflict} is true, {@code latestConfigJson} contains the
 * current server config for a reload option.
 */
public record ConfigSaveResultPayload(
		boolean success,
		String messageKey,
		String detail,
		long revision,
		boolean conflict,
		String latestConfigJson) implements CustomPacketPayload {
	private static final int MAX_CONFIG_CHARS = 262_144;

	public static final CustomPacketPayload.Type<ConfigSaveResultPayload> TYPE =
			new CustomPacketPayload.Type<>(Miner.id("config_save_result"));

	public static final StreamCodec<RegistryFriendlyByteBuf, ConfigSaveResultPayload> CODEC =
			StreamCodec.of(ConfigSaveResultPayload::write, ConfigSaveResultPayload::read);

	private static void write(RegistryFriendlyByteBuf buf, ConfigSaveResultPayload payload) {
		buf.writeBoolean(payload.success());
		buf.writeUtf(payload.messageKey());
		buf.writeUtf(payload.detail());
		buf.writeLong(payload.revision());
		buf.writeBoolean(payload.conflict());
		buf.writeUtf(payload.latestConfigJson(), MAX_CONFIG_CHARS);
	}

	private static ConfigSaveResultPayload read(RegistryFriendlyByteBuf buf) {
		return new ConfigSaveResultPayload(
				buf.readBoolean(),
				buf.readUtf(),
				buf.readUtf(),
				buf.readLong(),
				buf.readBoolean(),
				buf.readUtf(MAX_CONFIG_CHARS));
	}

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
