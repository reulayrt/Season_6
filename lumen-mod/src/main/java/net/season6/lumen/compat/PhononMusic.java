package net.season6.lumen.compat;

import com.metrovoc.phonon.audio.PlaybackState;
import com.metrovoc.phonon.block.SpeakerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/** Phonon access (only loaded when Phonon is installed): a speaker's station playback on the server. */
final class PhononMusic {
	static Music.State near(Level level, BlockPos center, int range) {
		SpeakerBlockEntity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (int cx = (center.getX() - range) >> 4; cx <= (center.getX() + range) >> 4; cx++) {
			for (int cz = (center.getZ() - range) >> 4; cz <= (center.getZ() + range) >> 4; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) continue;
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					if (!(be instanceof SpeakerBlockEntity speaker) || speaker.isRemoved()) continue;
					double d = speaker.getBlockPos().distSqr(center);
					if (d <= (double) range * range && d < bestDistance) {
						best = speaker;
						bestDistance = d;
					}
				}
			}
		}
		if (best == null) return null;
		var station = best.station();
		PlaybackState playback = station == null ? null : station.playback();
		if (playback == null || playback.resourceId() == null) return new Music.State(false, 0, null);
		return new Music.State(playback.isPlaying(), playback.getCurrentPositionMs(), playback.resourceId());
	}

	private PhononMusic() {}
}
