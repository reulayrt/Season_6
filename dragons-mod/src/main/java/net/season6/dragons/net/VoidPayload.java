package net.season6.dragons.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.dragons.Dragons;

/**
 * Server → nearby players (1.17.0): one of the Ender Dragon's void effects, played out by each client
 * ({@code client.VoidFx}) for {@code life} ticks.
 * <ul>
 * <li>{@link #HOLE}: a singularity at (x, y, z), {@code size} blocks across its dark heart; for its whole life it pulls
 * the local player toward it (sideways only) with an acceleration up to {@code pull} blocks a tick² within {@code reach}
 * blocks. The server deals the damage (its core, its collapse at the end).</li>
 * <li>{@link #RIFT}: a tear into the void standing at (x, y, z) (its bottom), {@code size} blocks high, facing yaw
 * {@code reach} degrees: where the dragon sinks away or bursts out.</li>
 * <li>{@link #STAR}: a falling star from (x, y, z) onto (x + {@code size}, {@code reach}, z + {@code pull}) (the second
 * point's x and z are offsets), arriving after {@code life} ticks.</li>
 * <li>{@link #NOVA}: the collapse (phase change): a sphere of dark light swelling from (x, y, z) to {@code size} blocks.</li>
 * <li>{@link #SHATTER} (1.19.0): a trial crystal bursting at (x, y, z): a pillar of light of colour {@code seed} (RGB) into
 * the sky, a ring, an arc of light into the dragon at offset ({@code size}, {@code reach}, {@code pull}).</li>
 * <li>{@link #PORTAL} (1.22.0): a swirling round portal centred at (x, y, z), {@code size} blocks across its rim, facing yaw
 * {@code reach} degrees and pitch {@code pull} degrees (0 upright, 90 lying flat): where the dragon dives in or hurtles
 * out, or a barrage spits its bolts from. Tears open over 5 ticks, snaps shut over its last 6.</li>
 * <li>{@link #TEAR} (1.22.0): space torn open, a jagged gash {@code size} blocks high and up to {@code pull} wide standing at
 * (x, y, z) (its middle), facing yaw {@code reach}: rips open over 2.5 s, swirls with the void, closes over its last 1.5 s.
 * A TEAR with size 0 closes every tear near (x, y, z) now.</li>
 * </ul>
 */
public record VoidPayload(int kind, double x, double y, double z, float size, float reach, float pull, int life, int seed) implements CustomPacketPayload {
	public static final int HOLE = 0, RIFT = 1, STAR = 2, NOVA = 3, SHATTER = 4, PORTAL = 5, TEAR = 6;
	public static final Type<VoidPayload> TYPE = new Type<>(Dragons.id("void"));
	public static final StreamCodec<RegistryFriendlyByteBuf, VoidPayload> CODEC = StreamCodec.ofMember(VoidPayload::write, VoidPayload::read);

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeVarInt(kind);
		buf.writeDouble(x);
		buf.writeDouble(y);
		buf.writeDouble(z);
		buf.writeFloat(size);
		buf.writeFloat(reach);
		buf.writeFloat(pull);
		buf.writeVarInt(life);
		buf.writeInt(seed);
	}

	private static VoidPayload read(RegistryFriendlyByteBuf buf) {
		return new VoidPayload(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
				buf.readVarInt(), buf.readInt());
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
