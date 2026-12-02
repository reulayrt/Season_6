package net.season6.lumen.client.audio;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import net.fabricmc.fabric.api.client.sound.v1.FabricSoundInstance;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.season6.lumen.Lumen;

/**
 * A positional sound fed by our own {@link AudioStream} (Fabric's sound API): no sound file, the
 * "sound" is a streamed placeholder. Jukebox / Note Blocks volume slider; fades out linearly to
 * {@code range} blocks.
 */
final class StreamSound extends AbstractTickableSoundInstance implements FabricSoundInstance {
	private static final Identifier LOCATION = Lumen.id("synth");
	private final Supplier<AudioStream> stream;
	private final Sound placeholder;

	StreamSound(Supplier<AudioStream> stream, BlockPos pos, int range) {
		super(SoundEvent.createVariableRangeEvent(LOCATION), SoundSource.RECORDS, SoundInstance.createUnseededRandom());
		this.stream = stream;
		this.placeholder = new Sound(LOCATION, ConstantFloat.of(1.0F), ConstantFloat.of(1.0F), 1, Sound.Type.FILE, true, false, range);
		this.x = pos.getX() + 0.5;
		this.y = pos.getY() + 0.5;
		this.z = pos.getZ() + 0.5;
		this.volume = 1.0F;
		this.looping = false;
		this.delay = 0;
		this.relative = false;
		this.attenuation = Attenuation.LINEAR;
	}

	@Override
	public WeighedSoundEvents resolve(SoundManager manager) {
		this.sound = placeholder;
		return new WeighedSoundEvents(LOCATION, null);
	}

	@Override
	public Sound getSound() {
		return placeholder;
	}

	@Override
	public CompletableFuture<AudioStream> getAudioStream(SoundBufferLibrary loader, Identifier id, boolean repeatInstantly) {
		return CompletableFuture.completedFuture(stream.get());
	}

	@Override
	public void tick() {}
}
