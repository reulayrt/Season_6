package net.season6.lumen.client.audio;

import net.season6.lumen.beat.BeatPattern;

/**
 * Lumen's synthesizer: every sound is computed, no samples or recordings. Drum voices (kick, snare,
 * clap, closed / open hat, perc), a saw + sub bass and a detuned-saw chord stab (both filtered, in the
 * machine's minor key), and the FX pads (air horn, riser, drop impact, siren) rendered to PCM once.
 * 44.1 kHz mono floats in -1..1.
 */
final class Synth {
	static final int SR = 44100;
	private static final double TAU = Math.PI * 2.0;

	private long seed = 0x2545F4914F6CDD1DL;

	/** White noise, -1..1 (xorshift). */
	float noise() {
		seed ^= seed << 13;
		seed ^= seed >>> 7;
		seed ^= seed << 17;
		return (seed >>> 40) / (float) (1L << 23) - 1.0F;
	}

	/** Semitones of the 0-based scale step {@code k} of the natural minor scale (wraps by octaves). */
	static int scaleSemis(int k) {
		return BeatPattern.MINOR[Math.floorMod(k, 7)] + 12 * Math.floorDiv(k, 7);
	}

	/** Bass root of {@code key} (0 = C): G1-F#2, low enough to thump, high enough for small speakers. */
	static double bassRoot(int key) {
		double f = 65.406 * Math.pow(2.0, key / 12.0);
		return key >= 7 ? f / 2.0 : f;
	}

	abstract static class Voice {
		private int n;
		private final int length;

		Voice(double seconds) {
			length = (int) (seconds * SR);
		}

		boolean done() {
			return n >= length;
		}

		float next() {
			float t = n / (float) SR;
			n++;
			return sample(t);
		}

		abstract float sample(float t);
	}

	/** One-pole high-pass on noise. */
	private final class Hiss {
		private float y, last;
		private final float a;

		Hiss(float a) {
			this.a = a;
		}

		float next() {
			float x = noise();
			y = a * (y + x - last);
			last = x;
			return y;
		}
	}

	Voice voice(int row, int value, int key, double stepSeconds) {
		return switch (row) {
			case BeatPattern.KICK -> new Voice(0.5) {
				double phase;

				@Override
				float sample(float t) {
					phase += (48.0 + 120.0 * Math.exp(-t * 30.0)) / SR;
					return (float) (Math.sin(TAU * phase) * Math.exp(-t * 6.5) * 0.95 + noise() * Math.exp(-t * 300.0) * 0.25);
				}
			};
			case BeatPattern.SNARE -> new Voice(0.3) {
				final Hiss hiss = new Hiss(0.75F);

				@Override
				float sample(float t) {
					return (float) (hiss.next() * Math.exp(-t * 18.0) * 0.55 + Math.sin(TAU * 190.0 * t) * Math.exp(-t * 28.0) * 0.35);
				}
			};
			case BeatPattern.CLAP -> new Voice(0.35) {
				final Hiss hiss = new Hiss(0.85F);

				@Override
				float sample(float t) {
					double env = 0;
					for (int k = 0; k < 3; k++) if (t >= k * 0.011) env += Math.exp(-(t - k * 0.011) * 180.0);
					if (t >= 0.033) env += 0.6 * Math.exp(-(t - 0.033) * 16.0);
					return (float) (hiss.next() * env * 0.5);
				}
			};
			case BeatPattern.HAT -> new Voice(0.08) {
				final Hiss hiss = new Hiss(0.97F);

				@Override
				float sample(float t) {
					return (float) (hiss.next() * Math.exp(-t * 55.0) * 0.3);
				}
			};
			case BeatPattern.OPEN_HAT -> new Voice(0.45) {
				final Hiss hiss = new Hiss(0.97F);

				@Override
				float sample(float t) {
					return (float) (hiss.next() * Math.exp(-t * 8.0) * 0.2);
				}
			};
			case BeatPattern.PERC -> new Voice(0.15) {
				@Override
				float sample(float t) {
					return (float) (Math.sin(TAU * 1650.0 * t) * Math.exp(-t * 45.0) * 0.25 + Math.sin(TAU * 820.0 * t) * Math.exp(-t * 35.0) * 0.2);
				}
			};
			case BeatPattern.BASS -> bass(bassRoot(key) * Math.pow(2.0, scaleSemis(value - 1) / 12.0), stepSeconds * 0.9);
			case BeatPattern.STAB -> stab(bassRoot(key) * 4.0, value - 1);
			default -> null;
		};
	}

	private Voice bass(double f, double length) {
		return new Voice(length + 0.12) {
			double phase, lp;

			@Override
			float sample(float t) {
				phase += f / SR;
				double saw = 2.0 * (phase - Math.floor(phase)) - 1.0;
				double x = 0.6 * saw + 0.5 * Math.sin(Math.PI * phase); // + sub an octave down
				double fc = 160.0 + 1500.0 * Math.exp(-t * 14.0);
				lp += (1.0 - Math.exp(-TAU * fc / SR)) * (x - lp);
				double env = Math.min(1.0, t / 0.004) * (t < length ? 1.0 : Math.exp(-(t - length) * 50.0));
				return (float) (lp * env * 0.55);
			}
		};
	}

	/** Diatonic chord on scale step {@code k} (triad + octave), two detuned saws per note. */
	private Voice stab(double root, int k) {
		double[] freqs = new double[8];
		int[] steps = { k, k + 2, k + 4, k + 7 };
		for (int i = 0; i < 4; i++) {
			double f = root * Math.pow(2.0, scaleSemis(steps[i]) / 12.0);
			freqs[i * 2] = f * 0.994;
			freqs[i * 2 + 1] = f * 1.006;
		}
		return new Voice(0.7) {
			final double[] phase = new double[8];
			double lp;

			@Override
			float sample(float t) {
				double x = 0;
				for (int i = 0; i < 8; i++) {
					phase[i] += freqs[i] / SR;
					x += 2.0 * (phase[i] - Math.floor(phase[i])) - 1.0;
				}
				x /= 4.0;
				double fc = 600.0 + 4000.0 * Math.exp(-t * 8.0);
				lp += (1.0 - Math.exp(-TAU * fc / SR)) * (x - lp);
				return (float) (lp * Math.min(1.0, t / 0.003) * Math.exp(-t * 5.0) * 0.5);
			}
		};
	}

	// --- FX pads, rendered once

	static final int AIR_HORN = 0, RISER = 1, DROP = 2, SIREN = 3;
	private static final short[][] PADS = new short[4][];

	static synchronized short[] pad(int pad) {
		if (PADS[pad] == null) PADS[pad] = render(pad);
		return PADS[pad];
	}

	private static short[] render(int pad) {
		Synth s = new Synth();
		double seconds = switch (pad) {
			case AIR_HORN -> 1.25;
			case RISER -> 4.0;
			case DROP -> 2.5;
			default -> 3.0;
		};
		int n = (int) (seconds * SR);
		short[] out = new short[n];
		double[] ph = new double[3];
		double lp = 0, phase = 0;
		for (int i = 0; i < n; i++) {
			double t = i / (double) SR, x;
			switch (pad) {
				case AIR_HORN -> {
					// three blasts of a brassy saw chord with vibrato, the last one dropping in pitch
					double env = blast(t, 0.0, 0.16) + blast(t, 0.22, 0.34) + blast(t, 0.42, 1.2);
					double bend = t > 1.0 ? Math.pow(2.0, -(t - 1.0) * 2.0) : 1.0;
					double vib = 1.0 + 0.01 * Math.sin(TAU * 6.0 * t);
					double[] ratio = { 1.0, 1.26, 1.5 };
					double saw = 0;
					for (int k = 0; k < 3; k++) {
						ph[k] += 415.0 * ratio[k] * vib * bend / SR;
						saw += 2.0 * (ph[k] - Math.floor(ph[k])) - 1.0;
					}
					lp += (1.0 - Math.exp(-TAU * 2600.0 / SR)) * (saw / 3.0 - lp);
					x = Math.tanh(lp * 2.5) * env * 0.55;
				}
				case RISER -> {
					// noise sweeping open + a rising whistle, getting louder for 4 s
					double fc = 300.0 * Math.pow(30.0, t / seconds);
					lp += (1.0 - Math.exp(-TAU * fc / SR)) * (s.noise() - lp);
					phase += 220.0 * Math.pow(8.0, t / seconds) / SR;
					double ramp = Math.pow(t / seconds, 1.5);
					x = (lp * 0.7 + Math.sin(TAU * phase) * 0.25) * ramp * (t > seconds - 0.02 ? (seconds - t) / 0.02 : 1.0);
				}
				case DROP -> {
					// sub boom falling in pitch + a crash of filtered noise
					phase += (30.0 + 70.0 * Math.exp(-t * 6.0)) / SR;
					double fc = 6000.0 * Math.exp(-t * 4.0) + 200.0;
					lp += (1.0 - Math.exp(-TAU * fc / SR)) * (s.noise() - lp);
					x = Math.tanh(Math.sin(TAU * phase) * Math.exp(-t * 1.8) * 0.85 + lp * Math.exp(-t * 3.0) * 0.55) * 0.9;
				}
				default -> {
					// siren wailing up and down
					phase += (900.0 + 450.0 * Math.sin(TAU * 1.6 * t)) / SR;
					double fade = Math.min(1.0, t / 0.1) * Math.min(1.0, (seconds - t) / 0.3);
					x = Math.tanh(3.0 * Math.sin(TAU * phase)) * 0.5 * fade;
				}
			}
			out[i] = (short) Math.round(Math.max(-1.0, Math.min(1.0, x)) * 32000.0);
		}
		return out;
	}

	private static double blast(double t, double from, double to) {
		if (t < from || t > to + 0.05) return 0;
		double attack = Math.min(1.0, (t - from) / 0.012);
		double release = t > to ? 1.0 - (t - to) / 0.05 : 1.0;
		return attack * release;
	}
}
