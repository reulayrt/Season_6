package net.season6.dragons.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.dragons.Dragons;

/**
 * Server → nearby players: a fireball leaves (x, y, z) with velocity (vx, vy, vz) blocks a tick and falls by
 * {@code gravity} a tick, until it hits a block or a player or {@code life} ticks pass. Clients fly and draw it
 * themselves ({@code client.Shots}), so it moves smoothly every frame however the packets arrive; the server runs the
 * same flight for the hits. One packet per fireball instead of a few particle packets every tick (those left gaps
 * whenever packets bunched up: the fireball flickered).
 */
public record ShotPayload(double x, double y, double z, double vx, double vy, double vz, float gravity, int life, boolean big)
		implements CustomPacketPayload {
	public static final Type<ShotPayload> TYPE = new Type<>(Dragons.id("shot"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ShotPayload> CODEC = StreamCodec.ofMember(ShotPayload::write, ShotPayload::read);

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeDouble(x);
		buf.writeDouble(y);
		buf.writeDouble(z);
		buf.writeDouble(vx);
		buf.writeDouble(vy);
		buf.writeDouble(vz);
		buf.writeFloat(gravity);
		buf.writeVarInt(life);
		buf.writeBoolean(big);
	}

	private static ShotPayload read(RegistryFriendlyByteBuf buf) {
		return new ShotPayload(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
				buf.readFloat(), buf.readVarInt(), buf.readBoolean());
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
