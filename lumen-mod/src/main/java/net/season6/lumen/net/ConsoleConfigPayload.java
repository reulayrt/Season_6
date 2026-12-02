package net.season6.lumen.net;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.lumen.Lumen;

/** Client → server: a console show's tempo, length, loop and "follow the music" settings. */
public record ConsoleConfigPayload(BlockPos pos, float bpm, int bars, boolean loop, boolean music) implements CustomPacketPayload {
	public static final Type<ConsoleConfigPayload> TYPE = new Type<>(Lumen.id("console_config"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ConsoleConfigPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, ConsoleConfigPayload::pos,
			ByteBufCodecs.FLOAT, ConsoleConfigPayload::bpm,
			ByteBufCodecs.VAR_INT, ConsoleConfigPayload::bars,
			ByteBufCodecs.BOOL, ConsoleConfigPayload::loop,
			ByteBufCodecs.BOOL, ConsoleConfigPayload::music,
			ConsoleConfigPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
