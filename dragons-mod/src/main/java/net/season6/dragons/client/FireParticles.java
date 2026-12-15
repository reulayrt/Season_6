package net.season6.dragons.client;

import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.Dragons;

/**
 * Fire effects for Vorgrath, tinted from near-white textures:
 * <ul>
 * <li>{@link Blast}: a tongue of flame (breath, bursts, pillars). Leaves fast, brakes hard, swells and cools from
 * white-yellow through orange to a dark red, rising a little.</li>
 * <li>{@link Wall}: a short, low flame for fire on the ground (rings, burning patches).</li>
 * <li>{@link Ember}: a glowing spark that drifts up, flickers and goes out.</li>
 * <li>{@link Cinder}: dark smoke that rolls upward and spreads (lit by the world, not glowing).</li>
 * <li>{@link Chunk}: a lump of magma that flies, falls, lands and cools.</li>
 * <li>{@link Mark}: a glowing telegraph mark on the ground (orange; locked = white-gold, bigger).</li>
 * </ul>
 */
public final class FireParticles {
	private static final int FULL_BRIGHT = 0xF000F0;

	private FireParticles() {}

	public static void register() {
		ParticleProviderRegistry reg = ParticleProviderRegistry.getInstance();
		reg.register(Dragons.FIRE_BLAST, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Blast(l, x, y, z, xd, yd, zd, sprites));
		reg.register(Dragons.FIRE_WALL, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Wall(l, x, y, z, xd, yd, zd, sprites));
		reg.register(Dragons.EMBER, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Ember(l, x, y, z, xd, yd, zd, sprites));
		reg.register(Dragons.CINDER, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Cinder(l, x, y, z, xd, yd, zd, sprites));
		reg.register(Dragons.MAGMA_CHUNK, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Chunk(l, x, y, z, xd, yd, zd, sprites));
		reg.register(Dragons.FIRE_MARK, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Mark(l, x, y, z, sprites, false));
		reg.register(Dragons.FIRE_MARK_LOCKED, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Mark(l, x, y, z, sprites, true));
	}

	/** 0 right at the camera, 1 from {@code range} blocks on. */
	private static float cameraFade(double x, double y, double z, double range) {
		Vec3 camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
		double d = Math.sqrt(camera.distanceToSqr(x, y, z)) / range;
		return d >= 1.0 ? 1.0F : (float) (d * d);
	}

	/** Flame colour: k 0 = white-hot, 0.35 = yellow-orange, 0.7 = orange, 1 = deep red. */
	private static void flame(SingleQuadParticle p, float k, float[] out) {
		float r, g, b;
		if (k < 0.35F) {
			float f = k / 0.35F;
			r = 1.0F;
			g = Mth.lerp(f, 0.97F, 0.74F);
			b = Mth.lerp(f, 0.82F, 0.28F);
		} else if (k < 0.7F) {
			float f = (k - 0.35F) / 0.35F;
			r = 1.0F;
			g = Mth.lerp(f, 0.74F, 0.42F);
			b = Mth.lerp(f, 0.28F, 0.1F);
		} else {
			float f = (k - 0.7F) / 0.3F;
			r = Mth.lerp(f, 1.0F, 0.62F);
			g = Mth.lerp(f, 0.42F, 0.16F);
			b = Mth.lerp(f, 0.1F, 0.06F);
		}
		out[0] = r;
		out[1] = g;
		out[2] = b;
	}

	private abstract static class Fire extends SingleQuadParticle {
		protected float spin;
		protected final float[] rgb = new float[3];

		Fire(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, sprites.get(level.getRandom()));
			this.xd = xd;
			this.yd = yd;
			this.zd = zd;
			this.roll = this.oRoll = random.nextFloat() * Mth.TWO_PI;
		}

		protected void heat(float k) {
			flame(this, k, rgb);
			setColor(rgb[0], rgb[1], rgb[2]);
		}

		@Override
		public void tick() {
			oRoll = roll;
			super.tick();
			roll += spin;
		}

		@Override
		protected Layer getLayer() {
			return SoftLayer.get();
		}
	}

	public static class Blast extends Fire {
		private final float startSize, endSize, peak;

		Blast(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, xd, yd, zd, sprites);
			this.hasPhysics = true;
			this.friction = 0.9F;
			this.gravity = -0.045F;
			this.lifetime = 14 + random.nextInt(10);
			this.startSize = 0.2F + random.nextFloat() * 0.15F;
			this.endSize = 1.2F + random.nextFloat() * 1.0F;
			this.peak = 0.85F + random.nextFloat() * 0.15F;
			this.spin = (random.nextFloat() - 0.5F) * 0.2F;
			this.quadSize = startSize;
			this.alpha = 0.0F;
			heat(0.0F);
		}

		@Override
		public void tick() {
			super.tick();
			if (removed) return;
			float k = (float) age / lifetime;
			float grow = 1.0F - (1.0F - k) * (1.0F - k);
			quadSize = startSize + (endSize - startSize) * grow;
			alpha = peak * Math.min(1.0F, age / 2.0F) * (1.0F - k * k * k) * cameraFade(x, y, z, 1.2 + quadSize);
			heat(Math.min(1.0F, k * 1.25F));
			spin *= 0.94F;
		}

		@Override
		public int getLightCoords(float partialTick) {
			return FULL_BRIGHT;
		}
	}

	public static class Wall extends Fire {
		private final float size;

		Wall(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, xd, yd, zd, sprites);
			this.hasPhysics = false;
			this.friction = 0.85F;
			this.gravity = -0.06F;
			this.lifetime = 8 + random.nextInt(6);
			this.size = 0.32F + random.nextFloat() * 0.22F;
			this.quadSize = size * 0.5F;
			this.roll = this.oRoll = (random.nextFloat() - 0.5F) * 0.5F;
			this.alpha = 0.0F;
			heat(0.15F);
		}

		@Override
		public void tick() {
			super.tick();
			if (removed) return;
			float k = (float) age / lifetime;
			quadSize = size * (0.5F + 0.5F * Mth.sin(Math.min(1.0F, k * 1.6F) * Mth.HALF_PI));
			alpha = 0.95F * Math.min(1.0F, age / 1.5F) * (1.0F - k * k) * cameraFade(x, y, z, 1.0 + quadSize);
			heat(0.15F + k * 0.8F);
		}

		@Override
		public int getLightCoords(float partialTick) {
			return FULL_BRIGHT;
		}
	}

	public static class Ember extends Fire {
		private final float size, phase;

		Ember(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, xd, yd, zd, sprites);
			this.hasPhysics = true;
			this.friction = 0.94F;
			this.gravity = -0.01F;
			this.lifetime = 18 + random.nextInt(26);
			this.size = 0.035F + random.nextFloat() * 0.05F;
			this.phase = random.nextFloat() * Mth.TWO_PI;
			this.quadSize = size;
			heat(0.1F + random.nextFloat() * 0.3F);
		}

		@Override
		public void tick() {
			super.tick();
			if (removed) return;
			xd += (random.nextFloat() - 0.5F) * 0.012F;
			zd += (random.nextFloat() - 0.5F) * 0.012F;
			float k = (float) age / lifetime;
			float flicker = 0.75F + 0.25F * Mth.sin(age * 1.3F + phase);
			quadSize = size * flicker * (1.0F - k * 0.5F);
			alpha = Math.min(1.0F, (1.0F - k) * 1.6F);
			heat(0.15F + k * 0.8F);
		}

		@Override
		public int getLightCoords(float partialTick) {
			return FULL_BRIGHT;
		}
	}

	public static class Cinder extends Fire {
		private final float startSize, endSize, peak;

		Cinder(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, xd, yd, zd, sprites);
			this.hasPhysics = true;
			this.friction = 0.95F;
			this.gravity = -0.012F;
			this.lifetime = 40 + random.nextInt(30);
			this.startSize = 0.6F + random.nextFloat() * 0.4F;
			this.endSize = 2.0F + random.nextFloat() * 1.4F;
			this.peak = 0.5F + random.nextFloat() * 0.2F;
			this.spin = (random.nextFloat() - 0.5F) * 0.04F;
			this.quadSize = startSize;
			this.alpha = 0.0F;
			float c = 0.16F + random.nextFloat() * 0.1F;
			setColor(c * 1.08F, c, c * 0.95F);
		}

		@Override
		public void tick() {
			super.tick();
			if (removed) return;
			float k = (float) age / lifetime;
			quadSize = startSize + (endSize - startSize) * Math.min(1.0F, k * 1.4F);
			alpha = peak * Math.min(1.0F, age / 5.0F) * (1.0F - k) * cameraFade(x, y, z, 1.0 + quadSize);
		}

		@Override
		public int getLightCoords(float partialTick) {
			int packed = super.getLightCoords(partialTick);
			return (packed & 0xFFFF0000) | Math.max(packed & 0xFFFF, 7 << 4);
		}
	}

	public static class Chunk extends Fire {
		private static final int COOL = 10;

		Chunk(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, xd, yd, zd, sprites);
			this.hasPhysics = true;
			this.friction = 0.98F;
			this.gravity = 1.0F;
			this.lifetime = 30 + random.nextInt(24);
			this.quadSize = 0.08F + random.nextFloat() * 0.12F;
			this.spin = (random.nextFloat() - 0.5F) * 0.5F;
			this.alpha = 1.0F;
			setColor(1.0F, 0.86F, 0.7F);
		}

		@Override
		public void tick() {
			super.tick();
			if (removed) return;
			if (onGround) {
				spin = 0.0F;
				if (age < lifetime - COOL) age = lifetime - COOL;
			}
			float k = (float) age / lifetime;
			// cools from glowing orange to dark rock
			setColor(Mth.lerp(k, 1.0F, 0.45F), Mth.lerp(k, 0.82F, 0.36F), Mth.lerp(k, 0.62F, 0.34F));
			alpha = Math.min(1.0F, (lifetime - age) / (float) COOL);
		}

		@Override
		public int getLightCoords(float partialTick) {
			float k = (float) age / lifetime;
			int packed = super.getLightCoords(partialTick);
			int block = Math.max(packed & 0xFFFF, (int) (15 * (1.0F - k * 0.7F)) << 4);
			return (packed & 0xFFFF0000) | block;
		}
	}

	/** A telegraph mark, re-sent by the server every few ticks. Full bright so it reads in the dark arena. */
	public static class Mark extends Fire {
		private final float size;

		Mark(ClientLevel level, double x, double y, double z, SpriteSet sprites, boolean locked) {
			super(level, x, y, z, 0, 0, 0, sprites);
			this.hasPhysics = false;
			this.gravity = 0.0F;
			this.friction = 1.0F;
			this.xd = this.yd = this.zd = 0;
			this.lifetime = 7;
			this.roll = this.oRoll = 0.0F;
			this.size = locked ? 0.36F : 0.26F;
			this.quadSize = size;
			if (locked) setColor(1.0F, 0.95F, 0.7F);
			else setColor(1.0F, 0.5F, 0.12F);
		}

		@Override
		public void tick() {
			super.tick();
			if (removed) return;
			float k = (float) age / lifetime;
			quadSize = size * (1.0F - 0.25F * k);
			alpha = 1.0F - k * k;
		}

		@Override
		public int getLightCoords(float partialTick) {
			return FULL_BRIGHT;
		}
	}
}
