package net.season6.dragons.net;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.season6.dragons.Dragons;
import net.season6.dragons.pet.Genes;
import net.season6.dragons.pet.PetKind;

/**
 * Server → owner: open (or refresh) a dragon's skill tree screen. Everything the screen shows: kind, genes, level, XP,
 * learned ranks, current stats, and whether the player can pay for a reset (a Nether Star, or creative).
 */
public record PetScreenPayload(int entityId, PetKind kind, Genes genes, int level, int xp, Map<String, Integer> skills, float health,
		float maxHealth, float attack, float armor, float speed, float flySpeed, boolean canReset, boolean refresh) implements CustomPacketPayload {
	public static final Type<PetScreenPayload> TYPE = new Type<>(Dragons.id("pet_screen"));
	public static final StreamCodec<RegistryFriendlyByteBuf, PetScreenPayload> CODEC = StreamCodec.ofMember(PetScreenPayload::write, PetScreenPayload::read);

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeVarInt(entityId);
		PetKind.STREAM_CODEC.encode(buf, kind);
		Genes.STREAM_CODEC.encode(buf, genes);
		buf.writeVarInt(level);
		buf.writeVarInt(xp);
		buf.writeVarInt(skills.size());
		skills.forEach((k, v) -> {
			buf.writeUtf(k, 64);
			buf.writeVarInt(v);
		});
		buf.writeFloat(health);
		buf.writeFloat(maxHealth);
		buf.writeFloat(attack);
		buf.writeFloat(armor);
		buf.writeFloat(speed);
		buf.writeFloat(flySpeed);
		buf.writeBoolean(canReset);
		buf.writeBoolean(refresh);
	}

	private static PetScreenPayload read(RegistryFriendlyByteBuf buf) {
		int id = buf.readVarInt();
		PetKind kind = PetKind.STREAM_CODEC.decode(buf);
		Genes genes = Genes.STREAM_CODEC.decode(buf);
		int level = buf.readVarInt(), xp = buf.readVarInt();
		int n = Math.min(buf.readVarInt(), 64);
		Map<String, Integer> skills = new HashMap<>();
		for (int i = 0; i < n; i++) skills.put(buf.readUtf(64), buf.readVarInt());
		return new PetScreenPayload(id, kind, genes, level, xp, skills, buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
				buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readBoolean());
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
