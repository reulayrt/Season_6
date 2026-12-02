package net.season6.lumen.client.audio;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import javax.sound.sampled.AudioFormat;

import net.minecraft.client.sounds.AudioStream;
import net.season6.lumen.beat.BeatPattern;
import org.lwjgl.BufferUtils;

/**
 * A playing beat machine, synthesized live in 150 ms chunks (the sound engine queues 4, so edits are
 * heard within ~0.6 s). Steps come from the tempo map, so tempo changes are followed. The loop is timed from the machine's beat-0 game tick: each chunk is placed
 * at game time now + the audio still queued ahead of it, and if the running count is more than 40 ms
 * off (server lag, a restart, a tempo change, the console resyncing to a song) it jumps to where the
 * beat grid is. So the drums stay with the lights.
 */
final class BeatStream implements AudioStream {
	static final AudioFormat FORMAT = new AudioFormat(Synth.SR, 16, 1, true, false);
	static final int CHUNK = 6615;
	private static final int MAX_VOICES = 32;

	private final BeatAudio.Entry entry;
	private final Synth synth = new Synth();
	private final List<Synth.Voice> voices = new ArrayList<>();
	private double sec;
	private long lastStep, lastStart = Long.MIN_VALUE;
	private long wallStart = -1;
	private double produced;

	BeatStream(BeatAudio.Entry entry) {
		this.entry = entry;
	}

	@Override
	public AudioFormat getFormat() {
		return FORMAT;
	}

	@Override
	public ByteBuffer read(int size) {
		BeatAudio.Snapshot s = entry.snapshot;
		ByteBuffer buf = BufferUtils.createByteBuffer(CHUNK * 2).order(ByteOrder.LITTLE_ENDIAN);
		long wall = System.nanoTime();
		if (wallStart < 0) wallStart = wall;
		double ahead = Math.max(0.0, produced - (wall - wallStart) / 1.0e9);
		double target = (BeatAudio.nowTicks() - s.startTick()) / 20.0 + ahead;
		if (lastStart != s.startTick() || Math.abs(sec - target) > 0.04) {
			sec = target;
			lastStart = s.startTick();
			double pos = s.map().beatAt(sec * 20.0) * 4.0;
			long step = (long) Math.floor(pos);
			double stepSec = 15.0 / s.map().bpmAt(pos / 4.0);
			// right at a step: play it; in the middle of one: wait for the next
			lastStep = (pos - step) * stepSec < 0.03 ? step - 1 : step;
		}
		for (int i = 0; i < CHUNK; i++) {
			double beat = s.map().beatAt(sec * 20.0);
			long step = (long) Math.floor(beat * 4.0);
			if (step != lastStep) {
				if (s.playing() && step >= 0 && step > lastStep) trigger(s, (int) (step % BeatPattern.STEPS), 15.0 / s.map().bpmAt(beat));
				lastStep = step;
			}
			float sum = 0;
			for (Iterator<Synth.Voice> it = voices.iterator(); it.hasNext();) {
				Synth.Voice v = it.next();
				sum += v.next();
				if (v.done()) it.remove();
			}
			float out = (float) Math.tanh(sum * s.volume() * 1.1F) * 0.9F;
			buf.putShort((short) Math.round(out * 32000.0F));
			sec += 1.0 / Synth.SR;
		}
		produced += CHUNK / (double) Synth.SR;
		buf.flip();
		return buf;
	}

	private void trigger(BeatAudio.Snapshot s, int column, double stepSec) {
		for (int row = 0; row < BeatPattern.ROWS; row++) {
			int value = s.pattern().get(row, column);
			if (value == 0 || voices.size() >= MAX_VOICES) continue;
			// any hi-hat hit chokes a ringing open hat, like a real hi-hat
			if ((row == BeatPattern.HAT || row == BeatPattern.OPEN_HAT) && openHat != null) {
				voices.remove(openHat);
				openHat = null;
			}
			Synth.Voice v = synth.voice(row, value, s.key(), stepSec);
			if (v == null) continue;
			if (row == BeatPattern.OPEN_HAT) openHat = v;
			voices.add(v);
		}
	}

	private Synth.Voice openHat;

	@Override
	public void close() {
		voices.clear();
	}
}
