package net.season6.lumen.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.season6.lumen.Lumen;
import net.season6.lumen.beat.BeatPattern;
import net.season6.lumen.show.Show;
import net.season6.lumen.show.TempoMap;

/**
 * Beat machine: a one-bar loop ({@link BeatPattern}) in a minor key, volume, and its own tempo / play
 * state. With a Light Console within {@link #LINK_RANGE} blocks it plays on that console's beat grid
 * instead (tempo, start, play / stop), so beats and lights move together (and, with a console that
 * follows a Phonon song, with the song). Clients synthesize the sound ({@code client.audio}).
 */
public class BeatMachineBlockEntity extends BlockEntity {
	public static final int LINK_RANGE = 16;
	private static final int RESCAN_TICKS = 40;

	private BeatPattern pattern = BeatPattern.preset(0);
	private float bpm = 128.0F;
	private int key = 9; // A minor
	private float volume = 0.8F;
	private boolean playing;
	private long startTick;

	private BlockPos console;
	private long scannedAt = Long.MIN_VALUE / 2;

	/** Tempo map, beat-0 game tick, playing; and whether it comes from a console. */
	public record Timing(TempoMap map, long startTick, boolean playing, boolean linked) {}

	public BeatMachineBlockEntity(BlockPos pos, BlockState state) {
		super(Lumen.BEAT_MACHINE_BE, pos, state);
	}

	public BeatPattern pattern() {
		return pattern;
	}

	public int key() {
		return key;
	}

	public float volume() {
		return volume;
	}

	public float ownBpm() {
		return bpm;
	}

	/** Linked console: the nearest within {@link #LINK_RANGE} blocks (rechecked every 2 s), or null. */
	public ConsoleBlockEntity console() {
		if (level == null) return null;
		long now = level.getGameTime();
		if (Math.abs(now - scannedAt) >= RESCAN_TICKS) {
			scannedAt = now;
			console = null;
			double best = Double.MAX_VALUE;
			for (int cx = (worldPosition.getX() - LINK_RANGE) >> 4; cx <= (worldPosition.getX() + LINK_RANGE) >> 4; cx++) {
				for (int cz = (worldPosition.getZ() - LINK_RANGE) >> 4; cz <= (worldPosition.getZ() + LINK_RANGE) >> 4; cz++) {
					LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
					if (chunk == null) continue;
					for (BlockEntity be : chunk.getBlockEntities().values()) {
						if (!(be instanceof ConsoleBlockEntity c) || c.isRemoved()) continue;
						double d = c.getBlockPos().distSqr(worldPosition);
						if (d <= LINK_RANGE * LINK_RANGE && d < best) {
							best = d;
							console = c.getBlockPos();
						}
					}
				}
			}
		}
		return console != null && level.getBlockEntity(console) instanceof ConsoleBlockEntity c ? c : null;
	}

	public Timing timing() {
		ConsoleBlockEntity c = console();
		if (c != null) return new Timing(c.show().tempoMap(), c.startTick(), c.playing(), true);
		return new Timing(TempoMap.constant(bpm), startTick, playing, false);
	}

	// --- edits / buttons (server)

	public void setStep(int row, int step, int value) {
		pattern.set(row, step, value);
		changed();
	}

	public void setConfig(float bpm, int key, float volume) {
		float clamped = Show.clampBpm(bpm);
		if (playing && level != null && clamped != this.bpm) {
			// keep the current beat where it is when the tempo changes
			double beat = (level.getGameTime() - startTick) * this.bpm / 1200.0;
			startTick = level.getGameTime() - Math.round(beat * 1200.0 / clamped);
		}
		this.bpm = clamped;
		this.key = Math.floorMod(key, 12);
		this.volume = Mth.clamp(volume, 0.0F, 1.0F);
		changed();
	}

	public void loadPreset(int index) {
		pattern = BeatPattern.preset(index);
		changed();
	}

	public void clearPattern() {
		pattern.clear();
		changed();
	}

	/** Play from the top: the linked console's show (lights + beats), or this machine alone. */
	public void play() {
		ConsoleBlockEntity c = console();
		if (c != null) {
			c.play();
			return;
		}
		if (level == null) return;
		playing = true;
		startTick = level.getGameTime();
		changed();
	}

	public void stop() {
		ConsoleBlockEntity c = console();
		if (c != null) {
			if (!c.show().music()) c.stop();
			return;
		}
		if (!playing) return;
		playing = false;
		changed();
	}

	private void changed() {
		setChanged();
		if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.store("pattern", BeatPattern.CODEC, pattern);
		output.putFloat("bpm", bpm);
		output.putInt("key", key);
		output.putFloat("volume", volume);
		output.putBoolean("playing", playing);
		output.putLong("start", startTick);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		pattern = input.read("pattern", BeatPattern.CODEC).orElseGet(() -> BeatPattern.preset(0));
		bpm = Mth.clamp(input.getFloatOr("bpm", 128.0F), Show.MIN_BPM, Show.MAX_BPM);
		key = Math.floorMod(input.getIntOr("key", 9), 12);
		volume = Mth.clamp(input.getFloatOr("volume", 0.8F), 0.0F, 1.0F);
		playing = input.getBooleanOr("playing", false);
		startTick = input.getLongOr("start", 0L);
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return saveWithoutMetadata(registries);
	}
}
