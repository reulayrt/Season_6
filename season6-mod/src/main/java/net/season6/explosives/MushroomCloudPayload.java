package net.season6.explosives;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import net.season6.Season6;

/**
 * Server → client: a Bomb's mushroom cloud is standing at {@code pos}, {@code age} ticks old. Sent on
 * detonation and again when a player joins or enters the dimension while one is still up.
 */
public record MushroomCloudPayload(Vec3 pos, int age, long seed) implements CustomPacketPayload {
	public static final Type<MushroomCloudPayload> TYPE = new Type<>(Season6.id("mushroom_cloud"));
	public static final StreamCodec<RegistryFriendlyByteBuf, MushroomCloudPayload> CODEC = StreamCodec.composite(
			Vec3.STREAM_CODEC, MushroomCloudPayload::pos,
			ByteBufCodecs.VAR_INT, MushroomCloudPayload::age,
			ByteBufCodecs.VAR_LONG, MushroomCloudPayload::seed,
			MushroomCloudPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
