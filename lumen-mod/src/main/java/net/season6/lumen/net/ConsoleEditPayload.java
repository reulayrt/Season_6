package net.season6.lumen.net;

import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.lumen.Lumen;
import net.season6.lumen.show.Cue;

/** Client → server: set ({@code cue} present) or delete the cue at {@code group} / {@code beat} of the console at {@code pos}. */
public record ConsoleEditPayload(BlockPos pos, int group, int beat, Optional<Cue> cue) implements CustomPacketPayload {
	public static final Type<ConsoleEditPayload> TYPE = new Type<>(Lumen.id("console_edit"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ConsoleEditPayload> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, ConsoleEditPayload::pos,
			ByteBufCodecs.VAR_INT, ConsoleEditPayload::group,
			ByteBufCodecs.VAR_INT, ConsoleEditPayload::beat,
			ByteBufCodecs.optional(Cue.STREAM_CODEC), ConsoleEditPayload::cue,
			ConsoleEditPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
