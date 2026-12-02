package net.season6.lumen.net;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.lumen.Lumen;

/** Server → clients near a beat machine: play FX pad {@code pad} (air horn, riser, drop, siren) at {@code pos}. */
public record PadPayload(BlockPos pos, int pad) implements CustomPacketPayload {
	public static final int PADS = 4;
	public static final Type<PadPayload> TYPE = new Type<>(Lumen.id("pad"));
	public static final StreamCodec<RegistryFriendlyByteBuf, PadPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, PadPayload::pos,
			ByteBufCodecs.VAR_INT, PadPayload::pad,
			PadPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
