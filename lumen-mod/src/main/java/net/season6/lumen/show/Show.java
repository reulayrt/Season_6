package net.season6.lumen.show;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;

/**
 * A light show: base tempo, tempo changes ("from bar N: X BPM"), length in bars (4 beats each, up to
 * 750 = 10 minutes even at 300 BPM), loop or play once, follow-the-music settings, and cues on a grid of
 * 16 groups × beats (one cue per cell, at most {@link #MAX_CUES}). Mutable; the console's block entity
 * owns one.
 */
public final class Show {
	public static final int BEATS_PER_BAR = 4, MAX_BARS = 750, GROUPS = 16, MAX_BEATS = MAX_BARS * BEATS_PER_BAR;
	/** Keeps a full show (sent to a player opening the console) under the 1 MiB packet limit. */
	public static final int MAX_CUES = 16384;
	public static final float MIN_BPM = 20.0F, MAX_BPM = 600.0F;
	/** Cell key = group * KEY + beat (beats < KEY). */
	private static final int KEY = 4096;

	public record TempoMark(int bar, float bpm) {
		public static final Codec<TempoMark> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("bar").forGetter(TempoMark::bar),
				Codec.FLOAT.fieldOf("bpm").forGetter(TempoMark::bpm)
		).apply(i, TempoMark::new));
	}

	public static final Codec<Show> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.FLOAT.optionalFieldOf("bpm", 128.0F).forGetter(Show::bpm),
			Codec.INT.optionalFieldOf("bars", 4).forGetter(Show::bars),
			Codec.BOOL.optionalFieldOf("loop", true).forGetter(Show::loop),
			Cue.CODEC.listOf().optionalFieldOf("cues", List.of()).forGetter(Show::cueList),
			Codec.BOOL.optionalFieldOf("music", false).forGetter(Show::music),
			Codec.INT.optionalFieldOf("offset_ms", 0).forGetter(Show::offsetMs),
			TempoMark.CODEC.listOf().optionalFieldOf("tempos", List.of()).forGetter(Show::tempoList)
	).apply(i, Show::new));

	/** Compact network form (a long show is sent whole when a player opens the console). */
	public static final StreamCodec<RegistryFriendlyByteBuf, Show> STREAM_CODEC = StreamCodec.of(
			(buf, show) -> {
				buf.writeFloat(show.bpm);
				buf.writeVarInt(show.bars);
				buf.writeBoolean(show.loop);
				buf.writeBoolean(show.music);
				buf.writeVarInt(show.offsetMs);
				buf.writeVarInt(show.tempos.size());
				for (var e : show.tempos.entrySet()) {
					buf.writeVarInt(e.getKey());
					buf.writeFloat(e.getValue());
				}
				buf.writeVarInt(show.cues.size());
				for (Cue cue : show.cues.values()) Cue.STREAM_CODEC.encode(buf, cue);
			},
			buf -> {
				float bpm = buf.readFloat();
				int bars = buf.readVarInt();
				boolean loop = buf.readBoolean(), music = buf.readBoolean();
				int offset = buf.readVarInt();
				int marks = Math.min(buf.readVarInt(), MAX_BARS);
				List<TempoMark> tempos = new ArrayList<>();
				for (int i = 0; i < marks; i++) tempos.add(new TempoMark(buf.readVarInt(), buf.readFloat()));
				int count = Math.min(buf.readVarInt(), MAX_CUES);
				List<Cue> cues = new ArrayList<>(count);
				for (int i = 0; i < count; i++) cues.add(Cue.STREAM_CODEC.decode(buf));
				return new Show(bpm, bars, loop, cues, music, offset, tempos);
			});

	private float bpm;
	private int bars;
	private boolean loop;
	/** Follow the nearest Phonon speaker's song (beat 1 = {@link #offsetMs} into the song). */
	private boolean music;
	private int offsetMs;
	/** bar (0-based, &gt; 0) → BPM from that bar on. */
	private final TreeMap<Integer, Float> tempos = new TreeMap<>();
	private final TreeMap<Integer, Cue> cues = new TreeMap<>();
	private TempoMap tempoMap;

	public Show() {
		this(128.0F, 4, true, List.of(), false, 0, List.of());
	}

	public Show(float bpm, int bars, boolean loop, List<Cue> cues, boolean music, int offsetMs, List<TempoMark> tempos) {
		setConfig(bpm, bars, loop);
		setMusic(music, offsetMs);
		for (TempoMark mark : tempos) setTempo(mark.bar(), mark.bpm());
		for (Cue cue : cues) put(cue);
	}

	public Show copy() {
		return new Show(bpm, bars, loop, cueList(), music, offsetMs, tempoList());
	}

	/** Everything but the cues (what clients near the console need: tempo, play state, music). */
	public Show withoutCues() {
		return new Show(bpm, bars, loop, List.of(), music, offsetMs, tempoList());
	}

	public static float clampBpm(float bpm) {
		return Mth.clamp(Math.round(bpm * 10.0F) / 10.0F, MIN_BPM, MAX_BPM);
	}

	private static int key(int group, int beat) {
		return group * KEY + beat;
	}

	public float bpm() {
		return bpm;
	}

	public int bars() {
		return bars;
	}

	public boolean loop() {
		return loop;
	}

	public boolean music() {
		return music;
	}

	public int offsetMs() {
		return offsetMs;
	}

	public void setMusic(boolean music, int offsetMs) {
		this.music = music;
		this.offsetMs = Mth.clamp(offsetMs, 0, 3_600_000);
	}

	public int totalBeats() {
		return bars * BEATS_PER_BAR;
	}

	public void setConfig(float bpm, int bars, boolean loop) {
		this.bpm = clampBpm(bpm);
		this.bars = Mth.clamp(bars, 1, MAX_BARS);
		this.loop = loop;
		tempoMap = null;
	}

	// --- tempo

	/** Tempo from bar {@code bar} (0-based) on; {@code bpm} &lt;= 0 removes the change. Bar 0 is the base tempo. */
	public void setTempo(int bar, float bpm) {
		if (bar <= 0) {
			if (bpm > 0) this.bpm = clampBpm(bpm);
		} else if (bar < MAX_BARS) {
			if (bpm > 0) tempos.put(bar, clampBpm(bpm));
			else tempos.remove(bar);
		}
		tempoMap = null;
	}

	/** The tempo change starting at bar {@code bar}, or 0. */
	public float tempoAt(int bar) {
		Float t = tempos.get(bar);
		return t == null ? 0 : t;
	}

	public Map<Integer, Float> tempos() {
		return tempos;
	}

	public List<TempoMark> tempoList() {
		List<TempoMark> out = new ArrayList<>();
		for (var e : tempos.entrySet()) out.add(new TempoMark(e.getKey(), e.getValue()));
		return out;
	}

	public TempoMap tempoMap() {
		if (tempoMap == null) tempoMap = TempoMap.of(bpm, tempos, totalBeats(), loop);
		return tempoMap;
	}

	// --- cues

	public Cue get(int group, int beat) {
		return cues.get(key(group, beat));
	}

	/** False if the show is full ({@link #MAX_CUES}) and this would be a new cell. */
	public boolean put(Cue cue) {
		int k = key(cue.group(), cue.beat());
		if (cues.size() >= MAX_CUES && !cues.containsKey(k)) return false;
		cues.put(k, cue);
		return true;
	}

	public void remove(int group, int beat) {
		cues.remove(key(group, beat));
	}

	public void clear() {
		cues.clear();
	}

	public Collection<Cue> cues() {
		return cues.values();
	}

	public List<Cue> cueList() {
		return new ArrayList<>(cues.values());
	}

	/** Cues on one beat (all groups). */
	public List<Cue> at(int beat) {
		List<Cue> out = new ArrayList<>();
		for (int g = 1; g <= GROUPS; g++) {
			Cue c = cues.get(key(g, beat));
			if (c != null) out.add(c);
		}
		return out;
	}

	/**
	 * The cue a group is showing on {@code beat}: its last cue at or before it, or (looping) the last
	 * cue of the loop. Null if the group has none yet.
	 */
	public Cue active(int group, int beat) {
		var entry = cues.floorEntry(key(group, Math.min(beat, totalBeats() - 1)));
		if (entry != null && entry.getValue().group() == group) return entry.getValue();
		if (!loop) return null;
		entry = cues.floorEntry(key(group, totalBeats() - 1));
		return entry != null && entry.getValue().group() == group ? entry.getValue() : null;
	}
}
