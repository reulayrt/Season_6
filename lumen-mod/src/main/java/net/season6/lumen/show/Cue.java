package net.season6.lumen.show;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;
import net.season6.lumen.light.LightSettings;

/**
 * One step of a light show: on {@code beat} (0-based), every light of {@code group} (1-16) takes
 * {@code settings} and keeps them until that group's next cue. {@code sync} &gt; 0 = the pattern (or,
 * for solid / off lights, the stage motion) does one cycle every {@code sync} beats; 0 = the
 * settings' own speed.
 */
public record Cue(int group, int beat, LightSettings settings, float sync) {
	public static final float[] SYNC_STEPS = { 0.0F, 0.25F, 0.5F, 1.0F, 2.0F, 4.0F, 8.0F, 16.0F };

	public static final Codec<Cue> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("group").forGetter(Cue::group),
			Codec.INT.fieldOf("beat").forGetter(Cue::beat),
			LightSettings.CODEC.fieldOf("settings").forGetter(Cue::settings),
			Codec.FLOAT.optionalFieldOf("sync", 0.0F).forGetter(Cue::sync)
	).apply(i, Cue::new));

	public static final StreamCodec<RegistryFriendlyByteBuf, Cue> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Cue::group,
			ByteBufCodecs.VAR_INT, Cue::beat,
			LightSettings.STREAM_CODEC, Cue::settings,
			ByteBufCodecs.FLOAT, Cue::sync,
			Cue::new);

	public Cue {
		group = Mth.clamp(group, 1, 16);
		beat = Mth.clamp(beat, 0, Show.MAX_BARS * Show.BEATS_PER_BAR - 1);
		sync = Mth.clamp(sync, 0.0F, 16.0F);
	}

	public Cue at(int group, int beat) {
		return new Cue(group, beat, settings, sync);
	}

	/** What the lights get when this cue fires in a show at {@code bpm} that started on tick {@code start}. */
	public LightSettings resolve(float bpm, long start) {
		float speed = sync > 0 ? settings.pattern().syncedSpeed(bpm, sync) : settings.speed();
		return settings.withTiming(speed, start);
	}
}
