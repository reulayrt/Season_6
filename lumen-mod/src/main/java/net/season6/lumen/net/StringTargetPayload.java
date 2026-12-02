package net.season6.lumen.net;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.lumen.Lumen;

/** Client → server: the Light Remote was used on a string light; {@code hook} owns that string. copy = sneaking. */
public record StringTargetPayload(BlockPos hook, boolean copy, boolean mainHand) implements CustomPacketPayload {
	public static final Type<StringTargetPayload> TYPE = new Type<>(Lumen.id("string_target"));
	public static final StreamCodec<RegistryFriendlyByteBuf, StringTargetPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, StringTargetPayload::hook,
			ByteBufCodecs.BOOL, StringTargetPayload::copy,
			ByteBufCodecs.BOOL, StringTargetPayload::mainHand,
			StringTargetPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
