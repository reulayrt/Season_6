package net.season6.dragons.net;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;

/**
 * Server → a fighter: play the boss track {@code dragons:music.<kind>.phase<phase>} (phase 0 = stop). The tracks are
 * not in the mod: they come from a separate resource pack (see {@code BossMusic} on the client).
 */
public record MusicPayload(String kind, int phase) implements CustomPacketPayload {
	public static final Type<MusicPayload> TYPE = new Type<>(Dragons.id("music"));
	public static final StreamCodec<RegistryFriendlyByteBuf, MusicPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, MusicPayload::kind,
			ByteBufCodecs.VAR_INT, MusicPayload::phase,
			MusicPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	public static void start(ServerPlayer p, DragonKind kind, int phase) {
		if (ServerPlayNetworking.canSend(p, TYPE)) ServerPlayNetworking.send(p, new MusicPayload(kind.id, phase));
	}

	public static void stop(ServerPlayer p) {
		if (ServerPlayNetworking.canSend(p, TYPE)) ServerPlayNetworking.send(p, new MusicPayload("", 0));
	}
}
