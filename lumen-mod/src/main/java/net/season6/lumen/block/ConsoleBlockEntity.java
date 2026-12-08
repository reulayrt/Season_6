package net.season6.lumen.block;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.season6.lumen.Lumen;
import net.season6.lumen.compat.Music;
import net.season6.lumen.light.Pattern;
import net.season6.lumen.show.Cue;
import net.season6.lumen.show.Show;
import net.season6.lumen.show.TempoMap;

/**
 * Light console: holds a {@link Show} and plays it. While playing, each beat's cues go to the lights
 * of their group within {@link #RANGE} blocks. Groups belong to a console: a remote linked to it (right-click
 * the console with the remote) puts lights in this console's groups, so consoles next to each other never clash.
 * Beats come from the show's tempo map (base BPM + tempo
 * changes) counted from the start tick; each cue's patterns are timed from the tick of its own beat, so
 * synced patterns stay on the beat through tempo changes and loops. Clients get everything but the cues
 * (play state, tempo, music status: the screen, playheads, beat machines); the cues go to a player when
 * they open the console ({@code ConsoleShowPayload}).
 */
public class ConsoleBlockEntity extends BlockEntity {
	public static final int RANGE = 64;
	private static final int RESCAN_TICKS = 40;
	/** Typical delay between hearing the downbeat and the "Beat 1" click arriving. */
	private static final int REACTION_MS = 120;

	private Show show = new Show();
	private boolean playing;
	private long startTick;
	private long lastBeat = -1;
	private int musicStatus;
	private UUID lastTrack;
	private boolean savingForClient;

	private Map<Integer, List<LightBlockEntity>> lights;
	private long scannedAt;
	private long scannedGeneration;

	public ConsoleBlockEntity(BlockPos pos, BlockState state) {
		super(Lumen.CONSOLE_BE, pos, state);
	}

	public Show show() {
		return show;
	}

	public boolean playing() {
		return playing;
	}

	public long startTick() {
		return startTick;
	}

	// --- edits (server, from the screen)

	public void setCue(Cue cue) {
		if (!show.put(cue)) return; // full
		changed();
		if (level == null) return;
		// stopped: a placed / edited / clicked cue shows on its group right away (programming preview);
		// playing: only a cue on the beat that is showing now
		if (!playing) fire(List.of(cue), Long.MIN_VALUE);
		else if (cue.beat() == index(currentBeat())) fire(List.of(cue), currentBeat());
	}

	public void removeCue(int group, int beat) {
		show.remove(group, beat);
		changed();
	}

	public void setConfig(float bpm, int bars, boolean loop, boolean music) {
		if (music != show.music()) {
			show.setMusic(music, show.offsetMs());
			musicStatus = 0;
			lastTrack = null;
			stop();
		}
		retime(() -> show.setConfig(bpm, bars, loop));
		changed();
	}

	/** Tempo change from bar {@code bar} (0 = the base tempo); {@code bpm} &lt;= 0 removes it. */
	public void setTempo(int bar, float bpm) {
		retime(() -> show.setTempo(bar, bpm));
		changed();
	}

	/** Applies a tempo / length change; while playing (not following music) the current beat stays where it is. */
	private void retime(Runnable change) {
		if (!playing || level == null || show.music()) {
			change.run();
			return;
		}
		long now = level.getGameTime();
		double beat = show.tempoMap().beatAt(now - startTick);
		change.run();
		startTick = now - Math.round(show.tempoMap().ticksAt(beat));
	}

	public void clearCues() {
		show.clear();
		changed();
	}

	// --- following a Phonon speaker's song

	/** 0 = music off, 1 = no speaker in range, 2 = speaker not playing, 3 = following a song. Synced (screen). */
	public int musicStatus() {
		return musicStatus;
	}

	/** "Beat 1": the song's position now (minus reaction time) becomes the show's beat 1. */
	public void downbeat() {
		if (level == null || !show.music()) return;
		Music.State m = Music.near(level, worldPosition);
		if (m == null || !m.playing()) return;
		show.setMusic(true, (int) Math.max(0, m.positionMs() - REACTION_MS));
		changed();
	}

	/**
	 * Music mode, every tick: play while the speaker plays, with the show's timeline locked to the song
	 * (beat 1 = offset into the song). Resyncs when the song is seeked, changes track or drifts by more
	 * than 2 ticks (server lag); stops (lights keep their look) when it pauses or stops.
	 */
	private void followMusic() {
		Music.State m = Music.near(level, worldPosition);
		int status = m == null ? 1 : m.playing() ? 3 : 2;
		if (status != musicStatus) {
			musicStatus = status;
			changed();
		}
		if (m == null || !m.playing()) {
			lastTrack = null;
			stop();
			return;
		}
		long now = level.getGameTime();
		long desired = now - Math.round((m.positionMs() - show.offsetMs()) / 50.0);
		boolean newTrack = !m.track().equals(lastTrack);
		lastTrack = m.track();
		if (playing && !newTrack && Math.abs(desired - startTick) <= 2) return;
		playing = true;
		startTick = desired;
		lights = null;
		long beat = currentBeat();
		if (show.loop() || (beat >= 0 && beat < show.totalBeats())) seek(beat);
		lastBeat = beat;
		changed();
	}

	// --- playback

	public void play() {
		if (level == null || show.music()) return; // music mode: the song starts and stops the show
		playing = true;
		startTick = level.getGameTime();
		lastBeat = -1;
		lights = null;
		// looping: groups start in the state the loop ends in, so the first pass looks like every later one
		if (show.loop()) seek(0);
		changed();
	}

	public void stop() {
		if (!playing) return;
		playing = false;
		changed();
	}

	/** Every grouped light in range goes dark (their colours stay; any cue or the remote brings them back). */
	public void blackout() {
		stop();
		if (level == null) return;
		for (LightBlockEntity light : LightScan.near(level, worldPosition, RANGE, -1)) {
			if (light.belongsTo(worldPosition)) light.apply(light.settings().withPattern(Pattern.OFF));
		}
	}

	/** Beat now, counting on across loops (negative before beat 1 in music mode). */
	private long currentBeat() {
		return (long) Math.floor(show.tempoMap().beatAt(level.getGameTime() - startTick));
	}

	/** Grid column of an absolute beat. */
	private long index(long beat) {
		return show.loop() ? Math.floorMod(beat, show.totalBeats()) : beat;
	}

	public static void serverTick(Level level, BlockPos pos, BlockState state, ConsoleBlockEntity console) {
		if (console.show.music()) console.followMusic();
		if (!console.playing) return;
		long beat = console.currentBeat();
		if (beat <= console.lastBeat) return;
		int total = console.show.totalBeats();
		if (!console.show.loop() && beat >= total) {
			for (long b = Math.max(0, console.lastBeat + 1); b < total; b++) console.fire(console.show.at((int) b), b);
			console.lastBeat = beat;
			// music mode: stay "playing" (silent) until the song ends, or the show would restart every tick
			if (!console.show.music()) console.stop();
			return;
		}
		if (beat < 0) {
			console.lastBeat = beat; // before beat 1 of a play-once show (music mode)
			return;
		}
		if (beat - console.lastBeat > 16) {
			// fell behind (lag, chunk was unloaded): jump to the state at this beat
			console.seek(beat);
		} else {
			for (long b = console.lastBeat + 1; b <= beat; b++) console.fire(console.show.at((int) console.index(b)), b);
		}
		console.lastBeat = beat;
	}

	/** Every group shows its active cue at absolute beat {@code beat}. */
	private void seek(long beat) {
		int idx = (int) index(beat);
		List<Cue> active = new ArrayList<>();
		for (int g = 1; g <= Show.GROUPS; g++) {
			Cue cue = show.active(g, idx);
			if (cue != null) active.add(cue);
		}
		fire(active, beat);
	}

	/**
	 * Sends cues to their groups. {@code beat} = the absolute beat being played (each cue is timed from
	 * the tick of its own beat in that pass), or {@code Long.MIN_VALUE} for a preview (timed from now).
	 */
	private void fire(List<Cue> cues, long beat) {
		if (cues.isEmpty() || level == null) return;
		Map<Integer, List<LightBlockEntity>> byGroup = lights();
		TempoMap map = show.tempoMap();
		int total = show.totalBeats();
		for (Cue cue : cues) {
			List<LightBlockEntity> targets = byGroup.get(cue.group());
			if (targets == null) continue;
			long epoch;
			if (beat == Long.MIN_VALUE) {
				epoch = level.getGameTime();
			} else {
				long abs = show.loop() ? Math.floorDiv(beat, total) * total + cue.beat() : cue.beat();
				if (abs > beat) abs -= total; // an active cue from the end of the previous pass
				epoch = startTick + Math.round(map.ticksAt(abs));
			}
			var settings = cue.resolve(map.bpmAt(cue.beat()), epoch);
			for (LightBlockEntity light : targets) {
				if (!light.isRemoved() && light.group() == cue.group() && light.belongsTo(worldPosition)) light.apply(settings);
			}
		}
	}

	private Map<Integer, List<LightBlockEntity>> lights() {
		long now = level.getGameTime();
		// rescan: first use, every 2 s (lights placed / loaded), and whenever any light changed group
		if (lights == null || now - scannedAt >= RESCAN_TICKS || now < scannedAt || scannedGeneration != LightBlockEntity.groupGeneration()) {
			lights = new HashMap<>();
			for (LightBlockEntity light : LightScan.near(level, worldPosition, RANGE, -1)) {
				if (light.belongsTo(worldPosition)) lights.computeIfAbsent(light.group(), g -> new ArrayList<>()).add(light);
			}
			scannedAt = now;
			scannedGeneration = LightBlockEntity.groupGeneration();
		}
		return lights;
	}

	// --- sync / save

	private void changed() {
		setChanged();
		if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		// clients don't get the cues (a 10-minute show is big); a player opening the console does
		output.store("show", Show.CODEC, savingForClient ? show.withoutCues() : show);
		output.putBoolean("playing", playing);
		output.putLong("start", startTick);
		if (musicStatus != 0) output.putInt("music_status", musicStatus);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		show = input.read("show", Show.CODEC).orElseGet(Show::new);
		playing = input.getBooleanOr("playing", false);
		startTick = input.getLongOr("start", 0L);
		musicStatus = input.getIntOr("music_status", 0);
		lastBeat = -1;
		lights = null;
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		savingForClient = true;
		try {
			return saveWithoutMetadata(registries);
		} finally {
			savingForClient = false;
		}
	}
}
