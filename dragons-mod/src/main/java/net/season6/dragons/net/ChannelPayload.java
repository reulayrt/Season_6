package net.season6.dragons.net;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.Dragons;

/**
 * Server → nearby players: Vorgrath ({@code entity}) starts channelling the arena's fire at her phase change. Clients
 * draw streams of fire from each of {@code sources} (the pillar crowns) into her chest and embers drawn up off the floor
 * ({@code floorY}) for as long as her phase-change animation is in its channel (timed from her synced action).
 */
public record ChannelPayload(int entity, double floorY, List<Vec3> sources) implements CustomPacketPayload {
	public static final Type<ChannelPayload> TYPE = new Type<>(Dragons.id("channel"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ChannelPayload> CODEC = StreamCodec.ofMember(ChannelPayload::write, ChannelPayload::read);

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeVarInt(entity);
		buf.writeDouble(floorY);
		buf.writeVarInt(sources.size());
		for (Vec3 v : sources) {
			buf.writeDouble(v.x);
			buf.writeDouble(v.y);
			buf.writeDouble(v.z);
		}
	}

	private static ChannelPayload read(RegistryFriendlyByteBuf buf) {
		int entity = buf.readVarInt();
		double floorY = buf.readDouble();
		int n = Math.min(64, buf.readVarInt());
		List<Vec3> sources = new ArrayList<>(n);
		for (int i = 0; i < n; i++) sources.add(new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()));
		return new ChannelPayload(entity, floorY, sources);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
