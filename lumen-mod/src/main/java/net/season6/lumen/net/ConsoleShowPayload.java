package net.season6.lumen.net;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.lumen.Lumen;
import net.season6.lumen.show.Show;

/** Server → the player who opened a console: its whole show (cues included); the client opens the editor. */
public record ConsoleShowPayload(BlockPos pos, Show show) implements CustomPacketPayload {
	public static final Type<ConsoleShowPayload> TYPE = new Type<>(Lumen.id("console_show"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ConsoleShowPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, ConsoleShowPayload::pos,
			Show.STREAM_CODEC, ConsoleShowPayload::show,
			ConsoleShowPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
