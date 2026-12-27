package com.xsdc.miner.network;

import com.xsdc.miner.Miner;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server-to-client response containing the current configuration as JSON and
 * whether the receiving player is allowed to modify it. The revision is used
 * for optimistic concurrency when saving.
 */
public record ConfigSnapshotPayload(
		String configJson,
		boolean canEdit,
		long revision) implements CustomPacketPayload {
	private static final int MAX_CONFIG_CHARS = 262_144;

	public static final CustomPacketPayload.Type<ConfigSnapshotPayload> TYPE =
			new CustomPacketPayload.Type<>(Miner.id("config_snapshot"));

	public static final StreamCodec<RegistryFriendlyByteBuf, ConfigSnapshotPayload> CODEC =
			StreamCodec.of(ConfigSnapshotPayload::write, ConfigSnapshotPayload::read);

	private static void write(RegistryFriendlyByteBuf buf, ConfigSnapshotPayload payload) {
		buf.writeUtf(payload.configJson(), MAX_CONFIG_CHARS);
		buf.writeBoolean(payload.canEdit());
		buf.writeLong(payload.revision());
	}

	private static ConfigSnapshotPayload read(RegistryFriendlyByteBuf buf) {
		return new ConfigSnapshotPayload(buf.readUtf(MAX_CONFIG_CHARS), buf.readBoolean(), buf.readLong());
	}

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
