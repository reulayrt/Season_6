package net.season6.explosives;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import net.season6.Season6;

/** Server → client: an explosive of {@code tier} (ExplosiveTier ordinal) went off at {@code pos}; play its effects. */
public record ExplosionFxPayload(int tier, Vec3 pos) implements CustomPacketPayload {
	public static final Type<ExplosionFxPayload> TYPE = new Type<>(Season6.id("explosion_fx"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ExplosionFxPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, ExplosionFxPayload::tier,
			Vec3.STREAM_CODEC, ExplosionFxPayload::pos,
			ExplosionFxPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
