package net.season6.lumen.client.audio;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import javax.sound.sampled.AudioFormat;

import net.minecraft.client.sounds.AudioStream;
import org.lwjgl.BufferUtils;

/** A rendered sound (an FX pad) played once: 16-bit mono chunks, then null (the channel runs out and stops). */
final class PcmStream implements AudioStream {
	private final short[] pcm;
	private int pos;

	PcmStream(short[] pcm) {
		this.pcm = pcm;
	}

	@Override
	public AudioFormat getFormat() {
		return BeatStream.FORMAT;
	}

	@Override
	public ByteBuffer read(int size) {
		if (pos >= pcm.length) return null;
		int n = Math.min(BeatStream.CHUNK, pcm.length - pos);
		ByteBuffer buf = BufferUtils.createByteBuffer(n * 2).order(ByteOrder.LITTLE_ENDIAN);
		for (int i = 0; i < n; i++) buf.putShort(pcm[pos + i]);
		pos += n;
		buf.flip();
		return buf;
	}

	@Override
	public void close() {}
}
