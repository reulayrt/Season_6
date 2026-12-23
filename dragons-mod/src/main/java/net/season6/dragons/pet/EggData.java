package net.season6.dragons.pet;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.RandomSource;

/**
 * What hatches from an egg: the dragon's kind and its genes. Carried by the egg item (data component {@code dragons:egg})
 * and by the placed egg's block entity, and copied back onto the item when the egg is broken.
 */
public record EggData(PetKind kind, Genes genes) {
	public static final Codec<EggData> CODEC = RecordCodecBuilder.create(i -> i.group(
			PetKind.CODEC.fieldOf("kind").forGetter(EggData::kind),
			Genes.CODEC.fieldOf("genes").forGetter(EggData::genes)
	).apply(i, EggData::new));

	public static final StreamCodec<ByteBuf, EggData> STREAM_CODEC = StreamCodec.composite(
			PetKind.STREAM_CODEC, EggData::kind,
			Genes.STREAM_CODEC, EggData::genes,
			EggData::new);

	/** A fresh egg of this kind (legendaries are always perfect); {@code like} = the boss whose kill gave it. */
	public static EggData fresh(PetKind kind, PetKind like, RandomSource r) {
		return new EggData(kind, kind.legendary() ? Genes.legendary(kind) : Genes.random(r, like));
	}
}
