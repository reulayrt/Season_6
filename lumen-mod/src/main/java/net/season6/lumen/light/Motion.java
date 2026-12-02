package net.season6.lumen.light;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/**
 * How a moving head aims, or how a laser fans its beams. {@link #aim} gives (pan, tilt) in degrees:
 * pan turns around the fixture's mounting axis, tilt leans away from it. {@code spread} = the
 * settings' angle (5-90°); {@code parity} = 0/1 by position (alternating sweeps); {@code seed} varies
 * the random motion per fixture.
 */
public enum Motion implements StringRepresentable {
	STILL("still"), SWEEP("sweep"), SWEEP_ALT("sweep_alt"), CIRCLE("circle"), FIGURE8("figure8"), RANDOM("random");

	public static final Codec<Motion> CODEC = StringRepresentable.fromEnum(Motion::values);

	private final String name;

	Motion(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return name;
	}

	public Motion next() {
		return values()[(ordinal() + 1) % values().length];
	}

	/** {pan, tilt} in degrees. */
	public float[] aim(LightSettings s, double seconds, int parity, long seed) {
		double t = seconds * s.speed() * 0.5;
		double spread = s.spread();
		double w = 2.0 * Math.PI * t;
		return switch (this) {
			case STILL -> new float[] { 0f, (float) spread };
			case SWEEP -> new float[] { 0f, (float) (spread * Math.sin(w)) };
			case SWEEP_ALT -> new float[] { 0f, (float) (spread * Math.sin(w) * (parity == 0 ? 1 : -1)) };
			case CIRCLE -> new float[] { (float) (360.0 * t % 360.0), (float) spread };
			case FIGURE8 -> new float[] { (float) (60.0 * Math.sin(w)), (float) (spread * Math.sin(2.0 * w)) };
			case RANDOM -> {
				double p = seed % 1000 / 100.0;
				yield new float[] { (float) (90.0 * Math.sin(w * 0.37 + p) + 60.0 * Math.sin(w * 0.71 + p * 2)),
						(float) (spread * (0.55 + 0.45 * Math.sin(w * 0.53 + p * 3))) };
			}
		};
	}
}
