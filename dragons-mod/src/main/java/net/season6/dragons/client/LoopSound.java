package net.season6.dragons.client;

import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * A looping sound that fades toward a volume its owner keeps setting and ends itself once that goes below 0 and it has
 * faded out. Positional ones follow a point (a null point also ends it); a null point supplier = heard everywhere
 * alike (the blizzard's wind).
 */
final class LoopSound extends AbstractTickableSoundInstance {
	private final Supplier<Vec3> at;
	private final DoubleSupplier want;
	private final float fadeIn, fadeOut;
	private float gain;
	private boolean ending;

	LoopSound(SoundEvent event, Supplier<Vec3> at, DoubleSupplier want, float fadeIn, float fadeOut) {
		super(event, SoundSource.HOSTILE, RandomSource.create());
		this.at = at;
		this.want = want;
		this.fadeIn = fadeIn;
		this.fadeOut = fadeOut;
		looping = true;
		delay = 0;
		volume = 0.01F;
		if (at == null) {
			relative = true;
			attenuation = SoundInstance.Attenuation.NONE;
		} else {
			Vec3 p = at.get();
			if (p != null) {
				x = p.x;
				y = p.y;
				z = p.z;
			}
		}
	}

	/** Fading out for good (a new one may start meanwhile). */
	boolean ending() {
		return ending || isStopped();
	}

	@Override
	public void tick() {
		double w = ending ? -1.0 : want.getAsDouble();
		if (at != null && !ending) {
			Vec3 p = at.get();
			if (p == null) w = -1.0;
			else {
				x = p.x;
				y = p.y;
				z = p.z;
			}
		}
		if (w < 0.0) ending = true;
		float target = (float) Math.max(0.0, w);
		gain = gain < target ? Math.min(target, gain + fadeIn) : Math.max(target, gain - fadeOut);
		if (ending && gain <= 0.0F) {
			stop();
			return;
		}
		volume = Math.max(0.01F, gain);
	}
}
