package net.season6.dragons.client;

import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.NoRenderParticle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.Dragons;

/**
 * Fire effects for Vorgrath, tinted from near-white textures:
 * <ul>
 * <li>{@link Blast}: a tongue of flame (breath, bursts, pillars). Leaves fast, brakes hard, swells and cools from
 * white-yellow through orange to a dark red, rising a little.</li>
 * <li>{@link Flame}: an upright, flickering tongue of flame (ground fire, rings, pillars, her body).</li>
 * <li>{@link Fireball}: a glowing ball of fire (bombs, meteors); {@link Column}: a pillar of flame built from one packet.</li>
 * <li>{@link Ember}: a glowing spark that drifts up, flickers and goes out.</li>
 * <li>{@link Cinder}: dark smoke that rolls upward and spreads (lit by the world, not glowing).</li>
 * <li>{@link Chunk}: a lump of magma that flies, falls, lands and cools.</li>
 * <li>{@link Mark}: a glowing telegraph mark on the ground (orange; locked = white-gold, bigger).</li>
 * </ul>
 */
public final class FireParticles {
	private static final int FULL_BRIGHT = 0xF000F0;
	/** The fireball sprites, kept for {@link #flyingFireball} (made directly, not through the particle provider). */
	private static SpriteSet fireballSprites;

	private FireParticles() {}

	public static void register() {
		ParticleProviderRegistry reg = ParticleProviderRegistry.getInstance();
		reg.register(Dragons.FIRE_BLAST, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Blast(l, x, y, z, xd, yd, zd, sprites));
		reg.register(Dragons.FIRE_WALL, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Flame(l, x, y, z, xd, yd, zd, sprites, 0.32F, 0.5F));
		reg.register(Dragons.FLAME, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Flame(l, x, y, z, xd, yd, zd, sprites, 0.45F, 0.3F));
		reg.register(Dragons.BIG_FLAME, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Flame(l, x, y, z, xd, yd, zd, sprites, 0.95F, 0.55F));
		reg.register(Dragons.FIREBALL, sprites -> {
			fireballSprites = sprites;
			return (t, l, x, y, z, xd, yd, zd, r) -> new Fireball(l, x, y, z, xd, yd, zd, sprites);
		});
		reg.register(Dragons.FIRE_COLUMN, (ParticleProvider<SimpleParticleType>) (t, l, x, y, z, xd, yd, zd, r) -> new Column(l, x, y, z, yd));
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

		/** Own group, own cap (see {@link BossParticleGroup}). */
		@Override
		public ParticleRenderType getGroup() {
			return BossParticleGroup.GROUP;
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

	/**
	 * An upright tongue of flame (turns only around the vertical axis, so it always stands up), its 8 frames played in
	 * a loop; the base sits at the spawn point. Colours are in the texture (white-hot core, yellow, orange, red rim).
	 */
	public static class Flame extends Fire {
		private final SpriteSet sprites;
		private final float size;
		private final int frame0;

		Flame(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites, float base, float spread) {
			super(level, x, y, z, xd, yd, zd, sprites);
			this.sprites = sprites;
			this.hasPhysics = false;
			this.friction = 0.9F;
			this.gravity = -0.02F;
			this.lifetime = 9 + random.nextInt(8);
			this.size = base * (1.0F - spread * 0.5F + random.nextFloat() * spread);
			this.frame0 = random.nextInt(8);
			this.roll = this.oRoll = (random.nextFloat() - 0.5F) * 0.25F;
			this.quadSize = size * 0.6F;
			// the quad is centred on the particle: lift it so the flame stands on the spawn point
			setPos(x, y + size * 0.85, z);
			this.xo = this.x;
			this.yo = this.y;
			this.zo = this.z;
			this.alpha = 0.0F;
			setColor(1.0F, 1.0F, 1.0F);
			setSprite(sprites.get(frame0, 7));
		}

		@Override
		public FacingCameraMode getFacingCameraMode() {
			return FacingCameraMode.LOOKAT_Y;
		}

		@Override
		public void tick() {
			super.tick();
			if (removed) return;
			float k = (float) age / lifetime;
			quadSize = size * (k < 0.25F ? 0.6F + 1.6F * k : 1.0F - 0.35F * (k - 0.25F) / 0.75F);
			alpha = Math.min(1.0F, age / 1.5F) * (k > 0.65F ? 1.0F - (k - 0.65F) / 0.35F : 1.0F) * cameraFade(x, y, z, 0.8 + quadSize);
			// dims and reddens as it dies down
			float c = 1.0F - 0.35F * k;
			setColor(1.0F, c, c * 0.9F);
			setSprite(sprites.get((frame0 + age / 2) % 8, 7));
		}

		@Override
		public int getLightCoords(float partialTick) {
			return FULL_BRIGHT;
		}
	}

	/**
	 * The head of a flying fireball ({@link Shots}): one particle for the whole flight that moves itself along the same
	 * arc as the server's (gravity, then move, no drag), so it is drawn smoothly between ticks. The tracker removes it
	 * when the fireball hits something. Null until the particle sprites are loaded.
	 */
	public static Fireball flyingFireball(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, double gravity, int life, boolean big) {
		if (fireballSprites == null) return null;
		return new Fireball(level, x, y, z, xd, yd, zd, fireballSprites).fly(gravity, life, big);
	}

	/**
	 * A wisp of fire drawn to a moving point ({@code target}, e.g. the orb at Vorgrath's chest while she channels):
	 * spirals in, speeding up, sheds sparks, and is gone when it gets there (or the target is). Made directly, not
	 * through a particle provider. Null until the particle sprites are loaded.
	 */
	public static Wisp wisp(ClientLevel level, double x, double y, double z, java.util.function.Supplier<Vec3> target, float size, double swirl) {
		if (fireballSprites == null) return null;
		return new Wisp(level, x, y, z, fireballSprites, target, size, swirl);
	}

	public static class Wisp extends Fire {
		private final SpriteSet sprites;
		private final java.util.function.Supplier<Vec3> target;
		private final float size;
		private final double swirl;
		private double speed = 0.25;

		Wisp(ClientLevel level, double x, double y, double z, SpriteSet sprites, java.util.function.Supplier<Vec3> target, float size, double swirl) {
			super(level, x, y, z, 0.0, 0.08, 0.0, sprites);
			this.sprites = sprites;
			this.target = target;
			this.size = size;
			this.swirl = swirl;
			this.hasPhysics = false;
			this.friction = 1.0F;
			this.gravity = 0.0F;
			this.lifetime = 90;
			this.quadSize = size * 0.4F;
			this.spin = (random.nextFloat() - 0.5F) * 0.5F;
			this.alpha = 0.0F;
			setColor(1.0F, 1.0F, 1.0F);
		}

		@Override
		public void tick() {
			Vec3 t = target.get();
			if (t == null) {
				remove();
				return;
			}
			double dx = t.x - x, dy = t.y - y, dz = t.z - z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (d < 0.9 || d < speed) {
				remove();
				return;
			}
			speed = Math.min(1.4, speed * 1.07 + 0.02);
			// toward the target, plus a sideways swirl (less as it closes in), so the streams spiral into it
			double nx = dx / d, ny = dy / d, nz = dz / d, sw = swirl * Math.min(1.0, d / 12.0);
			double wx = (nx - nz * sw) * speed, wy = ny * speed, wz = (nz + nx * sw) * speed;
			xd += (wx - xd) * 0.3;
			yd += (wy - yd) * 0.3;
			zd += (wz - zd) * 0.3;
			super.tick();
			if (removed) return;
			quadSize = size * Math.min(1.0F, 0.4F + age * 0.15F) * (d < 4 ? (float) Math.max(0.35, d / 4) : 1.0F);
			if (age % 2 == 0) setSprite(sprites.get(age / 2 % 4, 3));
			alpha = Math.min(1.0F, age / 3.0F) * cameraFade(x, y, z, 1.0 + quadSize);
			// a few sparks shed at random (an even trail read as a string of beads)
			if (random.nextFloat() < 0.3F) level.addParticle(Dragons.EMBER, x, y, z, -xd * 0.08 + (random.nextDouble() - 0.5) * 0.08, -yd * 0.08 + 0.02, -zd * 0.08 + (random.nextDouble() - 0.5) * 0.08);
		}

		@Override
		public int getLightCoords(float partialTick) {
			return FULL_BRIGHT;
		}
	}

	/** A glowing ball of fire with a ragged corona: short-lived (a fireball's trail), or a flying fireball's head. */
	public static class Fireball extends Fire {
		private final SpriteSet sprites;
		private float size;
		/** A flying head: keeps its size and changes frame every other tick. */
		private boolean steady;

		Fireball(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, xd, yd, zd, sprites);
			this.sprites = sprites;
			this.hasPhysics = false;
			this.friction = 0.8F;
			this.gravity = 0.0F;
			this.lifetime = 3 + random.nextInt(2);
			this.size = 0.75F + random.nextFloat() * 0.35F;
			this.quadSize = size;
			this.spin = (random.nextFloat() - 0.5F) * 0.4F;
			this.alpha = 1.0F;
			setColor(1.0F, 1.0F, 1.0F);
		}

		private Fireball fly(double g, int life, boolean big) {
			friction = 1.0F;
			gravity = (float) (g / 0.04); // Particle.tick: yd -= 0.04 * gravity, then move
			lifetime = life;
			size = big ? 1.4F : 1.0F;
			quadSize = size;
			steady = true;
			return this;
		}

		@Override
		public void tick() {
			super.tick();
			if (removed) return;
			if (steady) {
				quadSize = size;
				if (age % 2 == 0) setSprite(sprites.get(age / 2 % 4, 3));
			} else {
				quadSize = size * (1.0F - 0.2F * age / lifetime);
				setSprite(sprites.get(random.nextInt(4), 3));
			}
			alpha = cameraFade(x, y, z, 1.2 + quadSize);
		}

		@Override
		public int getLightCoords(float partialTick) {
			return FULL_BRIGHT;
		}
	}

	/** Builds a pillar of flame (height = the particle's y speed, default 5) out of big flames over ~0.6 s. */
	public static class Column extends NoRenderParticle {
		private final double height;

		Column(ClientLevel level, double x, double y, double z, double height) {
			super(level, x, y, z);
			this.height = height > 0.5 ? height : 5.0;
			this.lifetime = 12;
		}

		@Override
		public void tick() {
			if (age++ >= lifetime) {
				remove();
				return;
			}
			double grow = Math.min(1.0, age / 4.0) * height;
			for (int i = 0; i < 3; i++) {
				double h = random.nextDouble() * grow * 0.85;
				level.addParticle(Dragons.BIG_FLAME, true, true, x + (random.nextDouble() - 0.5) * 0.7, y + h, z + (random.nextDouble() - 0.5) * 0.7,
						(random.nextDouble() - 0.5) * 0.04, 0.12 + random.nextDouble() * 0.12, (random.nextDouble() - 0.5) * 0.04);
			}
			level.addParticle(Dragons.FLAME, true, true, x + (random.nextDouble() - 0.5) * 1.2, y, z + (random.nextDouble() - 0.5) * 1.2, 0, 0.05, 0);
			if (age % 2 == 0) level.addParticle(Dragons.EMBER, true, true, x, y + grow, z, (random.nextDouble() - 0.5) * 0.15, 0.2, (random.nextDouble() - 0.5) * 0.15);
			if (age == 6) level.addParticle(Dragons.CINDER, true, true, x, y + grow + 0.5, z, 0, 0.06, 0);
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
