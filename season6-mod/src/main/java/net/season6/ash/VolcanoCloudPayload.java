package net.season6.ash;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import net.season6.Season6;

/**
 * Server → client: a volcanic ash cloud over the vent at {@code vent}, {@code age} ticks old.
 * {@code eruptionEnd} / {@code end} are cloud ages (-1 = not known yet). Sent when the cloud starts,
 * when its eruption ends (end = next morning), when it's stopped, and to players who join or change
 * dimension while one is up.
 */
public record VolcanoCloudPayload(Vec3 vent, int age, long seed, int eruptionEnd, int end) implements CustomPacketPayload {
	public static final Type<VolcanoCloudPayload> TYPE = new Type<>(Season6.id("volcano_cloud"));
	public static final StreamCodec<RegistryFriendlyByteBuf, VolcanoCloudPayload> CODEC = StreamCodec.composite(
			Vec3.STREAM_CODEC, VolcanoCloudPayload::vent,
			ByteBufCodecs.VAR_INT, VolcanoCloudPayload::age,
			ByteBufCodecs.VAR_LONG, VolcanoCloudPayload::seed,
			ByteBufCodecs.VAR_INT, VolcanoCloudPayload::eruptionEnd,
			ByteBufCodecs.VAR_INT, VolcanoCloudPayload::end,
			VolcanoCloudPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
