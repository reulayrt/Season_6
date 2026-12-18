package net.season6.dragons.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.dragons.Dragons;

/**
 * Server → nearby players: a bolt of Mythrax's yellow lightning from (x1, y1, z1) to (x2, y2, z2), drawn by each client
 * ({@code client.Bolts}) as a jagged, forking ribbon that flickers for {@code life} ticks (no vanilla lightning bolt).
 * {@code width} is the core's half-width in blocks; {@code style} 0 = a strike from the sky (forks, lights up the
 * ground), 1 = an arc between two points (thin, few forks), 2 = a colossal strike (the phase change).
 */
public record BoltPayload(double x1, double y1, double z1, double x2, double y2, double z2, float width, int life, int seed, int style)
		implements CustomPacketPayload {
	public static final Type<BoltPayload> TYPE = new Type<>(Dragons.id("bolt"));
	public static final StreamCodec<RegistryFriendlyByteBuf, BoltPayload> CODEC = StreamCodec.ofMember(BoltPayload::write, BoltPayload::read);
	public static final int STRIKE = 0, ARC = 1, COLOSSAL = 2;

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeDouble(x1);
		buf.writeDouble(y1);
		buf.writeDouble(z1);
		buf.writeDouble(x2);
		buf.writeDouble(y2);
		buf.writeDouble(z2);
		buf.writeFloat(width);
		buf.writeVarInt(life);
		buf.writeInt(seed);
		buf.writeByte(style);
	}

	private static BoltPayload read(RegistryFriendlyByteBuf buf) {
		return new BoltPayload(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
				buf.readFloat(), buf.readVarInt(), buf.readInt(), buf.readByte());
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
