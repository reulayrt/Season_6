package net.season6.lumen.compat;

import java.util.UUID;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * Music a console can follow. Only Phonon speakers for now; without Phonon every call finds nothing
 * (its classes are only touched from {@link PhononMusic}, which is never loaded then).
 */
public final class Music {
	public static final boolean PHONON = FabricLoader.getInstance().isModLoaded("phonon");
	/** How far a console looks for a speaker. */
	public static final int RANGE = 16;

	/** A speaker's song: {@code track} = what is loaded, {@code positionMs} = where it is now. */
	public record State(boolean playing, long positionMs, UUID track) {}

	/** The nearest speaker within {@link #RANGE} blocks of {@code pos} (server side), or null. */
	public static State near(Level level, BlockPos pos) {
		return PHONON ? PhononMusic.near(level, pos, RANGE) : null;
	}

	private Music() {}
}
