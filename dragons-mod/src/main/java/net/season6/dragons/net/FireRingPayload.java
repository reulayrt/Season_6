package net.season6.dragons.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.dragons.Dragons;

/**
 * Server → nearby players: a ring of fire starts spreading along the ground at (x, y, z), {@code speed} blocks a tick,
 * up to {@code max} blocks out. Clients draw it ({@code client.FireRings}); the server checks hits with the same timing.
 * One packet per ring instead of hundreds of particle packets a tick.
 */
public record FireRingPayload(double x, double y, double z, float speed, float max) implements CustomPacketPayload {
	public static final Type<FireRingPayload> TYPE = new Type<>(Dragons.id("fire_ring"));
	public static final StreamCodec<RegistryFriendlyByteBuf, FireRingPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.DOUBLE, FireRingPayload::x,
			ByteBufCodecs.DOUBLE, FireRingPayload::y,
			ByteBufCodecs.DOUBLE, FireRingPayload::z,
			ByteBufCodecs.FLOAT, FireRingPayload::speed,
			ByteBufCodecs.FLOAT, FireRingPayload::max,
			FireRingPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
