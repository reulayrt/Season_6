package net.season6.lumen.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.lumen.Lumen;
import net.season6.lumen.light.LightSettings;

/**
 * Client → server: the Light Remote screen's new settings for the remote in {@code mainHand ? main : off}
 * hand: look, target (0 this light, 1 touching lights, 2 the light's group), group to set (-1 leave,
 * 0 none, 1-16) and whether only the group changes.
 */
public record RemoteUpdatePayload(LightSettings settings, int target, int group, boolean groupOnly, boolean mainHand) implements CustomPacketPayload {
	public static final Type<RemoteUpdatePayload> TYPE = new Type<>(Lumen.id("remote_update"));
	public static final StreamCodec<RegistryFriendlyByteBuf, RemoteUpdatePayload> CODEC = StreamCodec.composite(
			LightSettings.STREAM_CODEC, RemoteUpdatePayload::settings,
			ByteBufCodecs.VAR_INT, RemoteUpdatePayload::target,
			ByteBufCodecs.VAR_INT, RemoteUpdatePayload::group,
			ByteBufCodecs.BOOL, RemoteUpdatePayload::groupOnly,
			ByteBufCodecs.BOOL, RemoteUpdatePayload::mainHand,
			RemoteUpdatePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
