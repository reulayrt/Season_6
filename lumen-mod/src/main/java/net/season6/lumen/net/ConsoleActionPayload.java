package net.season6.lumen.net;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.lumen.Lumen;

/** Client → server: a console button ({@link #PLAY}, {@link #STOP}, {@link #BLACKOUT}, {@link #CLEAR}, {@link #DOWNBEAT} = "Beat 1"). */
public record ConsoleActionPayload(BlockPos pos, int action) implements CustomPacketPayload {
	public static final int PLAY = 0, STOP = 1, BLACKOUT = 2, CLEAR = 3, DOWNBEAT = 4;
	public static final Type<ConsoleActionPayload> TYPE = new Type<>(Lumen.id("console_action"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ConsoleActionPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, ConsoleActionPayload::pos,
			ByteBufCodecs.VAR_INT, ConsoleActionPayload::action,
			ConsoleActionPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
