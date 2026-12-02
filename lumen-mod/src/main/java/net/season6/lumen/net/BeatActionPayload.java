package net.season6.lumen.net;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.lumen.Lumen;

/** Client → server: a beat machine button: play, stop, clear, load preset {@code PRESET + i}, hit FX pad {@code PAD + i}. */
public record BeatActionPayload(BlockPos pos, int action) implements CustomPacketPayload {
	public static final int PLAY = 0, STOP = 1, CLEAR = 2, PRESET = 10, PAD = 20;
	public static final Type<BeatActionPayload> TYPE = new Type<>(Lumen.id("beat_action"));
	public static final StreamCodec<RegistryFriendlyByteBuf, BeatActionPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, BeatActionPayload::pos,
			ByteBufCodecs.VAR_INT, BeatActionPayload::action,
			BeatActionPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
