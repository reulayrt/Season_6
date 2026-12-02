package net.season6.lumen.client.audio;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.season6.lumen.beat.BeatPattern;
import net.season6.lumen.block.BeatMachineBlockEntity;
import net.season6.lumen.show.TempoMap;

/**
 * Client side of the beat machines: every tick, each machine within {@link #RANGE} blocks that is
 * playing gets one streamed sound ({@link BeatStream}); stopped, removed or far machines are silenced.
 * The streams read an immutable {@link Snapshot} (pattern, key, volume, tempo, beat-0 tick) taken on
 * the main thread. Also plays FX pads sent by the server.
 */
public final class BeatAudio {
	static final int RANGE = 64;

	record Snapshot(BeatPattern pattern, int key, float volume, TempoMap map, long startTick, boolean playing) {}

	static final class Entry {
		volatile Snapshot snapshot;
		StreamSound sound;
		boolean seen;
	}

	private static final Map<BlockPos, Entry> ENTRIES = new HashMap<>();
	private static ClientLevel lastLevel;
	private static volatile long clockTick, clockNanos;

	/** Game time (ticks, fractional) for the audio thread: the last client tick + time since it. */
	static double nowTicks() {
		long tick = clockTick, nanos = clockNanos;
		return tick + Math.min(1.5, (System.nanoTime() - nanos) / 5.0e7);
	}

	public static void tick(Minecraft mc) {
		if (mc.level != lastLevel) {
			stopAll(mc);
			lastLevel = mc.level;
		}
		if (mc.level == null || mc.player == null) return;
		clockNanos = System.nanoTime();
		clockTick = mc.level.getGameTime();
		for (Entry e : ENTRIES.values()) e.seen = false;
		BlockPos center = mc.player.blockPosition();
		for (int cx = (center.getX() - RANGE) >> 4; cx <= (center.getX() + RANGE) >> 4; cx++) {
			for (int cz = (center.getZ() - RANGE) >> 4; cz <= (center.getZ() + RANGE) >> 4; cz++) {
				LevelChunk chunk = mc.level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) continue;
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					if (!(be instanceof BeatMachineBlockEntity machine) || machine.isRemoved()) continue;
					if (machine.getBlockPos().distSqr(center) > (double) RANGE * RANGE) continue;
					update(mc, machine);
				}
			}
		}
		for (Iterator<Map.Entry<BlockPos, Entry>> it = ENTRIES.entrySet().iterator(); it.hasNext();) {
			Entry e = it.next().getValue();
			if (e.seen) continue;
			if (e.sound != null) mc.getSoundManager().stop(e.sound);
			it.remove();
		}
	}

	private static void update(Minecraft mc, BeatMachineBlockEntity machine) {
		BlockPos pos = machine.getBlockPos().immutable();
		Entry e = ENTRIES.computeIfAbsent(pos, p -> new Entry());
		e.seen = true;
		BeatMachineBlockEntity.Timing timing = machine.timing();
		e.snapshot = new Snapshot(machine.pattern().copy(), machine.key(), machine.volume(), timing.map(), timing.startTick(), timing.playing());
		boolean active = e.sound != null && mc.getSoundManager().isActive(e.sound);
		if (timing.playing()) {
			if (!active) {
				e.sound = new StreamSound(() -> new BeatStream(e), pos, 48);
				mc.getSoundManager().play(e.sound);
			}
		} else if (e.sound != null) {
			mc.getSoundManager().stop(e.sound);
			e.sound = null;
		}
	}

	/** FX pad hit on the machine at {@code pos} (from the server). */
	public static void pad(BlockPos pos, int pad) {
		if (pad < 0 || pad > 3) return;
		Minecraft mc = Minecraft.getInstance();
		short[] pcm = Synth.pad(pad);
		mc.getSoundManager().play(new StreamSound(() -> new PcmStream(pcm), pos, 96));
	}

	private static void stopAll(Minecraft mc) {
		for (Entry e : ENTRIES.values()) if (e.sound != null) mc.getSoundManager().stop(e.sound);
		ENTRIES.clear();
	}

	private BeatAudio() {}
}
