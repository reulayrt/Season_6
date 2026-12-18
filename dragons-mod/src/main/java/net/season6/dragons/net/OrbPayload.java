package net.season6.dragons.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.dragons.Dragons;

/**
 * Server → nearby players: a ball of lightning leaves (x, y, z) drifting (vx, vy, vz) blocks a tick with a wobble from
 * {@code seed} ({@link #wobble}), for at most {@code life} ticks. Clients fly and draw it themselves
 * ({@code client.Orbs}); the server flies the same path for the hits, and both end it on a block or a standing player.
 */
public record OrbPayload(double x, double y, double z, double vx, double vy, double vz, int life, int seed) implements CustomPacketPayload {
	public static final Type<OrbPayload> TYPE = new Type<>(Dragons.id("orb"));
	public static final StreamCodec<RegistryFriendlyByteBuf, OrbPayload> CODEC = StreamCodec.ofMember(OrbPayload::write, OrbPayload::read);

	/** Where the orb is t ticks after it left (the same on server and clients). */
	public static double[] position(double x, double y, double z, double vx, double vy, double vz, int seed, double t) {
		double a = (seed & 0xFFFF) / 65536.0 * Math.PI * 2, b = (seed >>> 16 & 0xFFFF) / 65536.0 * Math.PI * 2;
		double w = Math.min(1.0, t / 12.0); // the wobble grows as it leaves the mouth
		return new double[] {
				x + vx * t + Math.sin(t * 0.21 + a) * 0.9 * w,
				y + vy * t + Math.sin(t * 0.33 + b) * 0.45 * w,
				z + vz * t + Math.cos(t * 0.19 + a + b) * 0.9 * w };
	}

	public double[] at(double t) {
		return position(x, y, z, vx, vy, vz, seed, t);
	}

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeDouble(x);
		buf.writeDouble(y);
		buf.writeDouble(z);
		buf.writeDouble(vx);
		buf.writeDouble(vy);
		buf.writeDouble(vz);
		buf.writeVarInt(life);
		buf.writeInt(seed);
	}

	private static OrbPayload read(RegistryFriendlyByteBuf buf) {
		return new OrbPayload(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
				buf.readVarInt(), buf.readInt());
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
