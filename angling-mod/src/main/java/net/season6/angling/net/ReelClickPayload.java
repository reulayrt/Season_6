package net.season6.angling.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.angling.Angling;

/** Client → server: one fresh right-click press during a reel fight. */
public record ReelClickPayload() implements CustomPacketPayload {
	public static final ReelClickPayload INSTANCE = new ReelClickPayload();
	public static final Type<ReelClickPayload> TYPE = new Type<>(Angling.id("reel_click"));
	public static final StreamCodec<RegistryFriendlyByteBuf, ReelClickPayload> CODEC = StreamCodec.unit(INSTANCE);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
