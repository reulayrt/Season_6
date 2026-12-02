package net.season6.lumen.light;

import com.mojang.serialization.Codec;
import net.minecraft.util.Mth;
import net.minecraft.util.StringRepresentable;

/**
 * How a light's colour changes over time. Evaluated on clients from the shared game clock, so lights
 * with the same settings stay in step. {@code offset} spreads patterns across space: the light's
 * position (or a bulb's / beam's index), so chases and waves run along strips and strings.
 */
public enum Pattern implements StringRepresentable {
	SOLID("solid"), BREATHE("breathe"), STROBE("strobe"), FADE("fade"), RAINBOW("rainbow"), WAVE("wave"),
	CHASE("chase"), SPARKLE("sparkle"), OFF("off");

	public static final Codec<Pattern> CODEC = StringRepresentable.fromEnum(Pattern::values);

	private final String name;

	Pattern(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return name;
	}

	public Pattern next() {
		return values()[(ordinal() + 1) % values().length];
	}

	/**
	 * Length of one cycle in pattern time (seconds × speed): one breath, one strobe flash, one fade
	 * there and back, once round the rainbow, one chase step pair, one sparkle change. Solid and off
	 * lights use the stage-motion cycle (2), so a synced moving head sweeps on the beat.
	 */
	public double cycle() {
		return switch (this) {
			case STROBE -> 0.25;
			case RAINBOW, WAVE -> 4.0;
			case CHASE -> 1.0;
			case SPARKLE -> 1.0 / 6.0;
			default -> 2.0;
		};
	}

	/** Speed that makes one {@link #cycle} last {@code beats} beats at {@code bpm}. */
	public float syncedSpeed(float bpm, float beats) {
		return (float) (cycle() * bpm / (60.0 * beats));
	}

	/**
	 * Colour (0xRRGGBB, brightness applied) at {@code seconds}.
	 * @param offset position along the fixture / in the world, in blocks or element steps
	 * @param seed   per-light random seed (sparkle)
	 */
	public int color(LightSettings s, double seconds, double offset, long seed) {
		double t = seconds * s.speed();
		int a = s.colorA(), b = s.colorB();
		int c = switch (this) {
			case SOLID -> a;
			case BREATHE -> LightColor.scale(a, 0.2 + 0.8 * (0.5 + 0.5 * Math.sin(Math.PI * t)));
			case STROBE -> Mth.frac(t * 4.0) < 0.25 ? a : 0;
			case FADE -> LightColor.lerp(a, b, 0.5 + 0.5 * Math.sin(Math.PI * t));
			case RAINBOW -> LightColor.hsv(Mth.frac(t * 0.25), 1.0, 1.0);
			case WAVE -> LightColor.hsv(Mth.frac(t * 0.25 + offset * 0.06), 1.0, 1.0);
			case CHASE -> Mth.frac(t - offset * 0.125) < 0.5 ? a : b;
			case SPARKLE -> {
				long step = (long) Math.floor(t * 6.0);
				long h = (seed * 0x9E3779B97F4A7C15L) ^ (step * 0xBF58476D1CE4E5B9L) ^ (long) (offset * 7919);
				h ^= h >>> 31;
				yield (h & 7) == 0 ? a : LightColor.scale(b, 0.35);
			}
			case OFF -> 0;
		};
		return LightColor.scale(c, s.brightness());
	}
}
