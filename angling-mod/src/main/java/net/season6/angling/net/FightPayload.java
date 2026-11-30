package net.season6.angling.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.angling.Angling;

/**
 * Server → client, every tick of a reel fight and once at the end. state: 0 fighting, 1 caught,
 * 2 got away, 3 cancelled (no message).
 */
public record FightPayload(int state, Component fish, int stars, float progress, int ticksLeft, int ticksMax)
		implements CustomPacketPayload {
	public static final int FIGHTING = 0, CAUGHT = 1, ESCAPED = 2, CANCELLED = 3;

	public static final Type<FightPayload> TYPE = new Type<>(Angling.id("fight"));
	public static final StreamCodec<RegistryFriendlyByteBuf, FightPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, FightPayload::state,
			ComponentSerialization.STREAM_CODEC, FightPayload::fish,
			ByteBufCodecs.VAR_INT, FightPayload::stars,
			ByteBufCodecs.FLOAT, FightPayload::progress,
			ByteBufCodecs.VAR_INT, FightPayload::ticksLeft,
			ByteBufCodecs.VAR_INT, FightPayload::ticksMax,
			FightPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
