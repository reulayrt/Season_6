package net.season6.lumen.net;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.lumen.Lumen;

/** Client → server: tempo change "from bar {@code bar} (0-based): {@code bpm}"; bpm &lt;= 0 removes it. */
public record ConsoleTempoPayload(BlockPos pos, int bar, float bpm) implements CustomPacketPayload {
	public static final Type<ConsoleTempoPayload> TYPE = new Type<>(Lumen.id("console_tempo"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ConsoleTempoPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, ConsoleTempoPayload::pos,
			ByteBufCodecs.VAR_INT, ConsoleTempoPayload::bar,
			ByteBufCodecs.FLOAT, ConsoleTempoPayload::bpm,
			ConsoleTempoPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
