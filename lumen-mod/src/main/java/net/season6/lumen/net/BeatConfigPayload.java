package net.season6.lumen.net;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.lumen.Lumen;

/** Client → server: a beat machine's own tempo, key (0 = C) and volume. */
public record BeatConfigPayload(BlockPos pos, float bpm, int key, float volume) implements CustomPacketPayload {
	public static final Type<BeatConfigPayload> TYPE = new Type<>(Lumen.id("beat_config"));
	public static final StreamCodec<RegistryFriendlyByteBuf, BeatConfigPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, BeatConfigPayload::pos,
			ByteBufCodecs.FLOAT, BeatConfigPayload::bpm,
			ByteBufCodecs.VAR_INT, BeatConfigPayload::key,
			ByteBufCodecs.FLOAT, BeatConfigPayload::volume,
			BeatConfigPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
