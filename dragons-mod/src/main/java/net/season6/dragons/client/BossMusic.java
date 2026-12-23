package net.season6.dragons.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;

/**
 * Boss tracks: {@code dragons:music.<dragon>.phase1} / {@code phase2}, looping on the Music slider while the server
 * says so. The tracks aren't in the mod jar; a resource pack provides them (a {@code sounds.json} with those events).
 * Without the pack nothing plays and vanilla music carries on. While a track plays, vanilla music is held off
 * ({@code MusicManagerMixin}).
 */
public final class BossMusic {
	private static Track current;

	private BossMusic() {}

	public static boolean active() {
		return current != null && !current.isStopped();
	}

	/** phase 0 = stop. */
	public static void set(String kind, int phase) {
		Minecraft mc = Minecraft.getInstance();
		Identifier id = phase <= 0 ? null : Dragons.id("music." + kind + ".phase" + phase);
		if (current != null) {
			if (id != null && current.getIdentifier().equals(id) && !current.fading) return;
			current.fadeOut();
		}
		current = null;
		if (id == null || mc.getSoundManager().getSoundEvent(id) == null) return;
		mc.getMusicManager().stopPlaying();
		current = new Track(SoundEvent.createVariableRangeEvent(id));
		mc.getSoundManager().play(current);
	}

	/** Safety net: stop if the player leaves the arena without the server saying so (e.g. disconnect). */
	public static void tick(Minecraft mc) {
		if (current != null && (mc.level == null || !DragonKind.isArena(mc.level))) {
			current.fadeOut();
			current = null;
		}
	}

	private static final class Track extends AbstractTickableSoundInstance {
		private boolean fading;
		private float gain = 0.0F;

		Track(SoundEvent event) {
			super(event, SoundSource.MUSIC, RandomSource.create());
			looping = true;
			relative = true;
			attenuation = SoundInstance.Attenuation.NONE;
			volume = 0.01F;
		}

		void fadeOut() {
			fading = true;
		}

		@Override
		public void tick() {
			gain = fading ? gain - 0.025F : Math.min(1.0F, gain + 0.05F);
			if (gain <= 0.0F && fading) {
				stop();
				return;
			}
			volume = Math.max(0.01F, gain);
		}
	}
}
