package net.season6.lumen.net;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.lumen.Lumen;

/** Client → server: one step of a beat machine's pattern (0 = off, 1 = hit, 1-8 = note on bass / stab). */
public record BeatEditPayload(BlockPos pos, int row, int step, int value) implements CustomPacketPayload {
	public static final Type<BeatEditPayload> TYPE = new Type<>(Lumen.id("beat_edit"));
	public static final StreamCodec<RegistryFriendlyByteBuf, BeatEditPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, BeatEditPayload::pos,
			ByteBufCodecs.VAR_INT, BeatEditPayload::row,
			ByteBufCodecs.VAR_INT, BeatEditPayload::step,
			ByteBufCodecs.VAR_INT, BeatEditPayload::value,
			BeatEditPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
