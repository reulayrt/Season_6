package net.season6.dragons.pet;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * A dragon's genes, set when its egg is laid (boss egg or breeding) and fixed for life.
 * <ul>
 * <li>Stats, 0 - 1 each, like a horse's: vigor (health), might (bite damage), swiftness (walking and flying speed). A bred
 * egg gets (mother + father + random) / 3 for each, so good parents give good young but a perfect one is rare; 4% of the
 * time a stat mutates to a fresh random value. Legendaries have 1 in all three.</li>
 * <li>Looks (drakes only; legendaries look like their boss): body colour, markings colour, horn colour, eye colour, the
 * markings' pattern (0 none, 1 stripes, 2 spots, 3 saddle, 4 pale belly, 5 tipped), horns (0 swept, 1 ram, 2 crown,
 * 3 nose horn), back (0 spikes, 1 sail, 2 plates), tail tip (0 spade, 1 club, 2 plain), and ember: markings that glow.
 * Each look comes from one parent or the other, colours sometimes blend, and now and then one mutates.</li>
 * </ul>
 */
public record Genes(float vigor, float might, float swiftness, int primary, int secondary, int horn, int eyes, int look) {
	public static final int PATTERNS = 6, HORNS = 4, SPINES = 3, TAILS = 3;

	public static final Codec<Genes> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.floatRange(0.0F, 1.0F).fieldOf("vigor").forGetter(Genes::vigor),
			Codec.floatRange(0.0F, 1.0F).fieldOf("might").forGetter(Genes::might),
			Codec.floatRange(0.0F, 1.0F).fieldOf("swiftness").forGetter(Genes::swiftness),
			Codec.INT.fieldOf("primary").forGetter(Genes::primary),
			Codec.INT.fieldOf("secondary").forGetter(Genes::secondary),
			Codec.INT.fieldOf("horn").forGetter(Genes::horn),
			Codec.INT.fieldOf("eyes").forGetter(Genes::eyes),
			Codec.INT.fieldOf("look").forGetter(Genes::look)
	).apply(i, Genes::new));

	public static final StreamCodec<ByteBuf, Genes> STREAM_CODEC = StreamCodec.of((buf, g) -> {
		buf.writeFloat(g.vigor);
		buf.writeFloat(g.might);
		buf.writeFloat(g.swiftness);
		buf.writeInt(g.primary);
		buf.writeInt(g.secondary);
		buf.writeInt(g.horn);
		buf.writeInt(g.eyes);
		buf.writeInt(g.look);
	}, buf -> new Genes(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt()));

	// ---- palettes ------------------------------------------------------------------------------------------------

	/** Body colours: reds, oranges, golds, browns, greys, black, ivory, greens, blues, purples, rose. */
	private static final int[] BODY = { 0x9E2A22, 0xC23B22, 0xB5542C, 0xD9692A, 0xE0A030, 0xC8A040, 0x8C6A3A, 0x5A3A2A, 0x3A3638,
			0x1E1C22, 0x8A8A8E, 0xE6DCC8, 0x3C7A4A, 0x5A6E34, 0x2E7478, 0x2C4A8C, 0x3A3A9A, 0x5E3A8A, 0x7A2E5A, 0xC0607A };
	/** Markings / wing colours: cream, gold, black, white, red, orange, blue, green, purple, brown, silver, cyan. */
	private static final int[] MARK = { 0xF0E2C0, 0xF2C84A, 0x1A1A1A, 0xF4F4F4, 0xD8402A, 0xF08A2A, 0x3A6EC8, 0x4AA860, 0x8A4AC8,
			0x6A4A30, 0xC8C8D0, 0x30C0C0 };
	/** Horns: ivory, bone, black, bronze, gold, slate. */
	private static final int[] HORN = { 0xEDE3CE, 0xC9B78F, 0x2A2626, 0x9A6B3E, 0xD8B04A, 0x6E6A6A };
	/** Eyes: amber, gold, red, green, blue, violet, white, orange. */
	private static final int[] EYES = { 0xFFC23A, 0xFFE15A, 0xFF4A2A, 0x6AF06A, 0x5AC8FF, 0xC06AFF, 0xFFFFFF, 0xFF8A2A };

	/** Colours a boss's own common eggs lean toward (body, then markings): its likeness, for some of them. */
	private static int[][] bossPalette(PetKind kind) {
		return switch (kind) {
			case GLACIUS -> new int[][] { { 0xBFE3F5, 0x8FC0E0, 0xE6F2FA, 0x5A8CB8 }, { 0x3A6EA5, 0xFFFFFF, 0xA0E0FF } };
			case VORGRATH -> new int[][] { { 0x4A4643, 0x2E2A28, 0x7A3A24, 0x9E2A22 }, { 0xFF7A2E, 0xF2C84A, 0xFF4A1A } };
			case MYTHRAX -> new int[][] { { 0x3A3F58, 0x2A2E44, 0x5A5A7A, 0x8A7A3A }, { 0xF0C850, 0xFFE15A, 0xFFF0A0 } };
			case ENDER -> new int[][] { { 0x1C1628, 0x141020, 0x2C2242, 0x3A2A5A }, { 0xB57BFF, 0xD8B8FF, 0x8A4FE0 } };
			default -> null;
		};
	}

	// ---- accessors -----------------------------------------------------------------------------------------------

	public int pattern() {
		return look & 0xF;
	}

	public int horns() {
		return look >> 4 & 0xF;
	}

	public int spines() {
		return look >> 8 & 0xF;
	}

	public int tail() {
		return look >> 12 & 0xF;
	}

	/** Markings that glow (a rare look, "ember"). */
	public boolean ember() {
		return (look >> 16 & 1) != 0;
	}

	public static int look(int pattern, int horns, int spines, int tail, boolean ember) {
		return Mth.clamp(pattern, 0, PATTERNS - 1) | Mth.clamp(horns, 0, HORNS - 1) << 4 | Mth.clamp(spines, 0, SPINES - 1) << 8
				| Mth.clamp(tail, 0, TAILS - 1) << 12 | (ember ? 1 << 16 : 0);
	}

	/** The three stats together (0-1), for an overall grade. */
	public float overall() {
		return (vigor + might + swiftness) / 3.0F;
	}

	/** Letter grade of a stat: S, A, B, C, D. */
	public static String grade(float g) {
		return g >= 0.92F ? "S" : g >= 0.78F ? "A" : g >= 0.6F ? "B" : g >= 0.4F ? "C" : "D";
	}

	public static int gradeColor(float g) {
		return g >= 0.92F ? 0xFFFFD24A : g >= 0.78F ? 0xFF7CE07C : g >= 0.6F ? 0xFF7CC8F0 : g >= 0.4F ? 0xFFD0D0D0 : 0xFFB08080;
	}

	// ---- making genes ------------------------------------------------------------------------------------------

	/** A legendary: perfect stats, its boss's colours (passed on to drakes bred from it). */
	public static Genes legendary(PetKind kind) {
		int[][] p = bossPalette(kind);
		int body = p == null ? BODY[0] : p[0][0], mark = p == null ? MARK[0] : p[1][0];
		int eyes = switch (kind) {
			case GLACIUS -> 0xA0F0FF;
			case VORGRATH -> 0xFF8A2A;
			case MYTHRAX -> 0xFFE15A;
			case ENDER -> 0xD08CFF;
			default -> EYES[0];
		};
		return new Genes(1.0F, 1.0F, 1.0F, body, mark, kind == PetKind.MYTHRAX ? 0xD8B04A : kind == PetKind.ENDER ? 0x2A2236 : 0xEDE3CE, eyes, look(3, 0, 0, 0, false));
	}

	/**
	 * A fresh egg (a boss kill, or a creative egg placed without genes). {@code like} is the boss it came from: about a
	 * third of those eggs take that boss's colours.
	 */
	public static Genes random(RandomSource r, PetKind like) {
		float v = stat(r), m = stat(r), s = stat(r);
		int body = jitter(pick(r, BODY), r), mark = jitter(pick(r, MARK), r), horn = pick(r, HORN), eyes = pick(r, EYES);
		int[][] bp = like == null ? null : bossPalette(like);
		if (bp != null && r.nextFloat() < 0.35F) {
			body = jitter(pick(r, bp[0]), r);
			mark = pick(r, bp[1]);
		}
		boolean ember = false;
		float morph = r.nextFloat();
		if (morph < 0.02F) { // albino
			body = 0xEFE9E0;
			mark = 0xF2C8C8;
			horn = 0xEDE3CE;
			eyes = 0xFF3030;
		} else if (morph < 0.04F) { // melanistic
			body = 0x141216;
			mark = 0x5A1A1A;
			horn = 0x2A2626;
			eyes = 0xFFC23A;
		} else if (morph < 0.05F) { // ember: dark with glowing markings
			body = r.nextBoolean() ? 0x1E1C22 : 0x3A3638;
			mark = r.nextBoolean() ? 0xFF7A1A : 0xFFB02A;
			ember = true;
		}
		int pattern = r.nextInt(PATTERNS);
		if (ember && pattern == 0) pattern = 1 + r.nextInt(PATTERNS - 1);
		return new Genes(v, m, s, body, mark, horn, eyes, look(pattern, r.nextInt(HORNS), r.nextInt(SPINES), r.nextInt(TAILS), ember));
	}

	/** An egg bred from two dragons (horse rule for stats; each look from one parent, colours sometimes blended). */
	public static Genes breed(Genes a, Genes b, RandomSource r) {
		float v = inherit(a.vigor, b.vigor, r), m = inherit(a.might, b.might, r), s = inherit(a.swiftness, b.swiftness, r);
		int body = colour(a.primary, b.primary, BODY, r), mark = colour(a.secondary, b.secondary, MARK, r);
		int horn = r.nextFloat() < 0.06F ? pick(r, HORN) : r.nextBoolean() ? a.horn : b.horn;
		int eyes = r.nextFloat() < 0.06F ? pick(r, EYES) : r.nextBoolean() ? a.eyes : b.eyes;
		int pattern = trait(a.pattern(), b.pattern(), PATTERNS, r), horns = trait(a.horns(), b.horns(), HORNS, r);
		int spines = trait(a.spines(), b.spines(), SPINES, r), tail = trait(a.tail(), b.tail(), TAILS, r);
		// ember markings: likely when both parents have them, sometimes from one, rarely out of nowhere
		float emberOdds = a.ember() && b.ember() ? 0.6F : a.ember() || b.ember() ? 0.25F : 0.005F;
		boolean ember = r.nextFloat() < emberOdds;
		if (ember && pattern == 0) pattern = 1 + r.nextInt(PATTERNS - 1);
		return new Genes(v, m, s, body, mark, horn, eyes, look(pattern, horns, spines, tail, ember));
	}

	private static float stat(RandomSource r) {
		return (r.nextFloat() + r.nextFloat()) / 2.0F;
	}

	private static float inherit(float a, float b, RandomSource r) {
		if (r.nextFloat() < 0.04F) return r.nextFloat();
		return Mth.clamp((a + b + r.nextFloat()) / 3.0F, 0.0F, 1.0F);
	}

	private static int trait(int a, int b, int count, RandomSource r) {
		return r.nextFloat() < 0.08F ? r.nextInt(count) : r.nextBoolean() ? a : b;
	}

	private static int colour(int a, int b, int[] palette, RandomSource r) {
		float x = r.nextFloat();
		if (x < 0.42F) return a;
		if (x < 0.84F) return b;
		if (x < 0.95F) return blend(a, b, 0.3F + r.nextFloat() * 0.4F);
		return jitter(pick(r, palette), r);
	}

	private static int pick(RandomSource r, int[] a) {
		return a[r.nextInt(a.length)];
	}

	private static int blend(int a, int b, float t) {
		int r = Math.round(Mth.lerp(t, a >> 16 & 0xFF, b >> 16 & 0xFF)), g = Math.round(Mth.lerp(t, a >> 8 & 0xFF, b >> 8 & 0xFF)),
				bl = Math.round(Mth.lerp(t, a & 0xFF, b & 0xFF));
		return r << 16 | g << 8 | bl;
	}

	/** A shade lighter or darker, so two dragons of the same colour still differ a little. */
	private static int jitter(int c, RandomSource r) {
		float k = 0.88F + r.nextFloat() * 0.24F;
		int red = Mth.clamp(Math.round((c >> 16 & 0xFF) * k), 0, 255), g = Mth.clamp(Math.round((c >> 8 & 0xFF) * k), 0, 255),
				b = Mth.clamp(Math.round((c & 0xFF) * k), 0, 255);
		return red << 16 | g << 8 | b;
	}
}
