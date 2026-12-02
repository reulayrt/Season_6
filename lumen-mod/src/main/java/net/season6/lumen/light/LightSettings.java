package net.season6.lumen.light;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;

/**
 * Everything a light shows: two colours (0xRRGGBB), a pattern, speed (×0.25-64), brightness (0-1),
 * and for stage fixtures a motion and its angle (spread, degrees). Stored on lights (block entity)
 * and on the Light Remote (item component). {@code epoch}: game tick the patterns count from
 * (0 = the world clock; a console show sets its start so patterns run on its beat).
 */
public record LightSettings(int colorA, int colorB, Pattern pattern, float speed, float brightness, Motion motion, float spread, long epoch) {
	public static final LightSettings DEFAULT = new LightSettings(0xFFFFFF, 0x2040FF, Pattern.SOLID, 1.0F, 1.0F, Motion.STILL, 30.0F);

	public static final Codec<LightSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("color_a", DEFAULT.colorA).forGetter(LightSettings::colorA),
			Codec.INT.optionalFieldOf("color_b", DEFAULT.colorB).forGetter(LightSettings::colorB),
			Pattern.CODEC.optionalFieldOf("pattern", DEFAULT.pattern).forGetter(LightSettings::pattern),
			Codec.FLOAT.optionalFieldOf("speed", DEFAULT.speed).forGetter(LightSettings::speed),
			Codec.FLOAT.optionalFieldOf("brightness", DEFAULT.brightness).forGetter(LightSettings::brightness),
			Motion.CODEC.optionalFieldOf("motion", DEFAULT.motion).forGetter(LightSettings::motion),
			Codec.FLOAT.optionalFieldOf("spread", DEFAULT.spread).forGetter(LightSettings::spread),
			Codec.LONG.optionalFieldOf("epoch", 0L).forGetter(LightSettings::epoch)
	).apply(i, LightSettings::new));

	/** Compact network form (~30 bytes; a long console show sends thousands). */
	public static final StreamCodec<RegistryFriendlyByteBuf, LightSettings> STREAM_CODEC = StreamCodec.of(
			(buf, s) -> {
				buf.writeInt(s.colorA);
				buf.writeInt(s.colorB);
				buf.writeVarInt(s.pattern.ordinal());
				buf.writeFloat(s.speed);
				buf.writeFloat(s.brightness);
				buf.writeVarInt(s.motion.ordinal());
				buf.writeFloat(s.spread);
				buf.writeVarLong(s.epoch);
			},
			buf -> new LightSettings(buf.readInt(), buf.readInt(), Pattern.values()[Math.clamp(buf.readVarInt(), 0, Pattern.values().length - 1)],
					buf.readFloat(), buf.readFloat(), Motion.values()[Math.clamp(buf.readVarInt(), 0, Motion.values().length - 1)], buf.readFloat(), buf.readVarLong()));

	public LightSettings {
		colorA &= 0xFFFFFF;
		colorB &= 0xFFFFFF;
		speed = Mth.clamp(speed, 0.25F, 64.0F);
		brightness = Mth.clamp(brightness, 0.0F, 1.0F);
		spread = Mth.clamp(spread, 5.0F, 90.0F);
	}

	/** Without a time origin: patterns run on the world clock (lights set by hand). */
	public LightSettings(int colorA, int colorB, Pattern pattern, float speed, float brightness, Motion motion, float spread) {
		this(colorA, colorB, pattern, speed, brightness, motion, spread, 0L);
	}

	public LightSettings withPattern(Pattern pattern) {
		return new LightSettings(colorA, colorB, pattern, speed, brightness, motion, spread, epoch);
	}

	public LightSettings withColorA(int rgb) {
		return new LightSettings(rgb, colorB, pattern, speed, brightness, motion, spread, epoch);
	}

	/** Same look, patterns timed from game tick {@code epoch} (a show's start, so patterns line up with its beat). */
	public LightSettings withTiming(float speed, long epoch) {
		return new LightSettings(colorA, colorB, pattern, speed, brightness, motion, spread, epoch);
	}

	/** Light level a light emits with these settings, out of its maximum (patterns don't animate light). */
	public int lightLevel(int max) {
		if (pattern == Pattern.OFF || brightness <= 0.01F) return 0;
		return Mth.clamp(Math.round(max * brightness), 1, 15);
	}
}
