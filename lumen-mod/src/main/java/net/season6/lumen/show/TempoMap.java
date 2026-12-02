package net.season6.lumen.show;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A show's tempo over time: the base BPM from bar 1, then "from bar N: X BPM" changes. Converts between
 * game ticks since the show's start and beats (fractional), looping if the show loops (the tempo map
 * starts over with each pass). Immutable; shared with the audio thread.
 */
public final class TempoMap {
	private final double[] segBeat, segTick;
	private final float[] segBpm;
	private final int loopBeats;
	private final double loopTicks;

	private TempoMap(List<double[]> segments, int loopBeats) {
		int n = segments.size();
		segBeat = new double[n];
		segTick = new double[n];
		segBpm = new float[n];
		for (int i = 0; i < n; i++) {
			segBeat[i] = segments.get(i)[0];
			segTick[i] = segments.get(i)[1];
			segBpm[i] = (float) segments.get(i)[2];
		}
		this.loopBeats = loopBeats;
		this.loopTicks = loopBeats > 0 ? rawTicks(loopBeats) : 0;
	}

	/** One tempo, no loop. */
	public static TempoMap constant(float bpm) {
		List<double[]> s = new ArrayList<>();
		s.add(new double[] { 0, 0, bpm });
		return new TempoMap(s, 0);
	}

	/** {@code marks}: bar index (0-based, &gt; 0) → BPM from that bar on, sorted. */
	static TempoMap of(float baseBpm, Map<Integer, Float> marks, int totalBeats, boolean loop) {
		List<double[]> s = new ArrayList<>();
		s.add(new double[] { 0, 0, baseBpm });
		for (var mark : marks.entrySet()) {
			double beat = mark.getKey() * (double) Show.BEATS_PER_BAR;
			if (beat <= 0 || beat >= totalBeats) continue;
			double[] last = s.getLast();
			double tick = last[1] + (beat - last[0]) * 1200.0 / last[2];
			s.add(new double[] { beat, tick, mark.getValue() });
		}
		return new TempoMap(s, loop ? totalBeats : 0);
	}

	private int segmentByTick(double t) {
		int i = segTick.length - 1;
		while (i > 0 && segTick[i] > t) i--;
		return i;
	}

	private int segmentByBeat(double b) {
		int i = segBeat.length - 1;
		while (i > 0 && segBeat[i] > b) i--;
		return i;
	}

	private double rawBeat(double t) {
		int i = segmentByTick(t);
		return segBeat[i] + (t - segTick[i]) * segBpm[i] / 1200.0;
	}

	private double rawTicks(double b) {
		int i = segmentByBeat(b);
		return segTick[i] + (b - segBeat[i]) * 1200.0 / segBpm[i];
	}

	/** Beat (fractional, counting on across loops) {@code ticks} after the start. */
	public double beatAt(double ticks) {
		if (loopTicks <= 0) return rawBeat(ticks);
		double n = Math.floor(ticks / loopTicks);
		return n * loopBeats + rawBeat(ticks - n * loopTicks);
	}

	/** Ticks after the start at which {@code beat} (counting on across loops) happens. */
	public double ticksAt(double beat) {
		if (loopBeats <= 0) return rawTicks(beat);
		double n = Math.floor(beat / loopBeats);
		return n * loopTicks + rawTicks(beat - n * loopBeats);
	}

	public float bpmAt(double beat) {
		if (loopBeats > 0) beat = beat - Math.floor(beat / loopBeats) * loopBeats;
		return segBpm[segmentByBeat(beat)];
	}
}
