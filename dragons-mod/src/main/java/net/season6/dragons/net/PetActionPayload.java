package net.season6.dragons.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.dragons.Dragons;

/** Client → server, from the skill tree screen: learn one rank of {@code node}, or reset the whole tree (costs a Nether Star). */
public record PetActionPayload(int entityId, int action, String node) implements CustomPacketPayload {
	public static final int LEARN = 0, RESET = 1;
	public static final Type<PetActionPayload> TYPE = new Type<>(Dragons.id("pet_action"));
	public static final StreamCodec<RegistryFriendlyByteBuf, PetActionPayload> CODEC = StreamCodec.ofMember(PetActionPayload::write, PetActionPayload::read);

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeVarInt(entityId);
		buf.writeVarInt(action);
		buf.writeUtf(node, 64);
	}

	private static PetActionPayload read(RegistryFriendlyByteBuf buf) {
		return new PetActionPayload(buf.readVarInt(), buf.readVarInt(), buf.readUtf(64));
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
