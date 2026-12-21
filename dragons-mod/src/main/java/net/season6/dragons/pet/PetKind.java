package net.season6.dragons.pet;

import com.mojang.serialization.Codec;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.season6.dragons.DragonKind;

/**
 * The dragons a player can hatch. The Fire Drake is the common dragon (every boss kill gives an egg; it breeds); the young
 * Glacius, Vorgrath, Mythrax and (1.17.0) Ender Dragon are the legendaries (a small chance on a boss's own egg, one guaranteed once all the
 * bosses are beaten, or bred from two legendaries). Each kind is its own entity type, egg block and egg item
 * ({@code dragons:<eggId>}: the legendary egg items are the boss eggs of 1.0.0-1.11.0, now placeable).
 */
public enum PetKind implements StringRepresentable {
	DRAKE("fire_drake", "drake_egg", Element.FIRE, null, 0xE8743B),
	GLACIUS("young_glacius", "glacius_egg", Element.FROST, DragonKind.GLACIUS, 0x9FD8FF),
	VORGRATH("young_vorgrath", "vorgrath_egg", Element.FIRE, DragonKind.VORGRATH, 0xFF7A2E),
	MYTHRAX("young_mythrax", "mythrax_egg", Element.STORM, DragonKind.MYTHRAX, 0xFFE14A),
	/** 1.17.0: the young Ender Dragon, from the Ascendant (its first kill always gives one). */
	ENDER("young_ender", "ender_egg", Element.VOID, DragonKind.ENDER, 0xB57BFF);

	public static final Codec<PetKind> CODEC = StringRepresentable.fromEnum(PetKind::values);
	public static final StreamCodec<ByteBuf, PetKind> STREAM_CODEC = ByteBufCodecs.idMapper(i -> values()[Math.floorMod(i, values().length)], Enum::ordinal);

	public final String id, eggId;
	public final Element element;
	/** The boss this legendary hatches from (null = the common drake). */
	public final DragonKind boss;
	public final int color;

	/** Set by {@link Pets} at registration. */
	EntityType<DragonPet> type;
	Block eggBlock;
	Item egg;

	PetKind(String id, String eggId, Element element, DragonKind boss, int color) {
		this.id = id;
		this.eggId = eggId;
		this.element = element;
		this.boss = boss;
		this.color = color;
	}

	public boolean legendary() {
		return boss != null;
	}

	public EntityType<DragonPet> type() {
		return type;
	}

	public Block eggBlock() {
		return eggBlock;
	}

	public Item egg() {
		return egg;
	}

	public Component displayName() {
		return Component.translatable("entity.dragons." + id);
	}

	public static PetKind of(DragonKind boss) {
		for (PetKind k : values()) if (k.boss == boss) return k;
		return DRAKE;
	}

	@Override
	public String getSerializedName() {
		return id;
	}

	/** What a dragon breathes, and so which moves its skill tree teaches. */
	public enum Element {
		FIRE, FROST, STORM, VOID
	}
}
