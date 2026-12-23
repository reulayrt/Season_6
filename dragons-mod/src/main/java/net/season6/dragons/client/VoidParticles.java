package net.season6.dragons.client;

import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.Dragons;

/**
 * The Ender Dragon Ascendant's void (1.17.0):
 * <ul>
 * <li>{@link Puff}: a puff of dark violet void, swelling and thinning out (its breath, impacts, rifts).</li>
 * <li>{@link Star}: a tiny white-violet star that twinkles and goes out.</li>
 * <li>{@link Mote}: a speck of violet light drifting slowly; near a singularity it is drawn in, swirling
 * ({@link VoidFx#drawIn}). Also the ambient specks of its arena.</li>
 * <li>{@link Mark}: a glowing telegraph mark (violet; white once locked).</li>
 * </ul>
 */
public final class VoidParticles {
	private static final int FULL_BRIGHT = 0xF000F0;

	private VoidParticles() {}

	public static void register() {
		ParticleProviderRegistry reg = ParticleProviderRegistry.getInstance();
		reg.register(Dragons.VOID_PUFF, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Puff(l, x, y, z, xd, yd, zd, sprites));
		reg.register(Dragons.VOID_STAR, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Star(l, x, y, z, xd, yd, zd, sprites));
		reg.register(Dragons.VOID_MOTE, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Mote(l, x, y, z, xd, yd, zd, sprites));
		reg.register(Dragons.VOID_MARK, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Mark(l, x, y, z, sprites, false));
		reg.register(Dragons.VOID_MARK_LOCKED, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Mark(l, x, y, z, sprites, true));
	}

	/** 0 right at the camera, 1 from {@code range} blocks on. */
	private static float cameraFade(double x, double y, double z, double range) {
		Vec3 camera = net.minecraft.client.Minecraft.getInstance().gameRenderer.mainCamera().position();
		double d = Math.sqrt(camera.distanceToSqr(x, y, z)) / range;
		return (float) Mth.clamp(d * d, 0.0, 1.0);
	}

	private abstract static class Base extends SingleQuadParticle {
		Base(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
			super(level, x, y, z, sprites.get(level.getRandom()));
		}

		@Override
		protected Layer getLayer() {
			return SoftLayer.get();
		}

		@Override
		public ParticleRenderType getGroup() {
			return BossParticleGroup.GROUP;
		}

		@Override
		public int getLightCoords(float partialTick) {
			return FULL_BRIGHT;
		}
	}

	public static class Puff extends Base {
		private final float startSize, endSize, peak;

		Puff(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, sprites);
			this.xd = xd;
			this.yd = yd;
			this.zd = zd;
			this.hasPhysics = false;
			this.friction = 0.9F;
			this.gravity = -0.01F;
			this.lifetime = 14 + random.nextInt(16);
			this.startSize = 0.35F + random.nextFloat() * 0.35F;
			this.endSize = 1.2F + random.nextFloat() * 1.1F;
			this.peak = 0.55F + random.nextFloat() * 0.25F;
			this.roll = this.oRoll = random.nextFloat() * Mth.TWO_PI;
			this.quadSize = startSize;
			this.alpha = 0.0F;
			// deep violet to near black, a few lit from within
			float c = random.nextFloat();
			if (c < 0.25F) setColor(0.55F, 0.32F, 0.9F);
			else setColor(Mth.lerp(c, 0.2F, 0.07F), Mth.lerp(c, 0.1F, 0.03F), Mth.lerp(c, 0.36F, 0.14F));
		}

		@Override
		public void tick() {
			super.tick();
			if (removed) return;
			float k = (float) age / lifetime;
			oRoll = roll;
			roll += 0.02F;
			quadSize = startSize + (endSize - startSize) * Math.min(1.0F, k * 1.5F);
			alpha = peak * Math.min(1.0F, age / 3.0F) * (1.0F - k) * (1.0F - k) * cameraFade(x, y, z, 2.5 + 1.5 * quadSize); // big puffs fade well before the camera (their texels show up close)
		}
	}

	public static class Star extends Base {
		private final float size;
		private final float phase;

		Star(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, sprites);
			this.xd = xd + (random.nextDouble() - 0.5) * 0.02;
			this.yd = yd + (random.nextDouble() - 0.5) * 0.02;
			this.zd = zd + (random.nextDouble() - 0.5) * 0.02;
			this.hasPhysics = false;
			this.friction = 0.9F;
			this.gravity = 0.0F;
			this.lifetime = 10 + random.nextInt(16);
			this.size = 0.06F + random.nextFloat() * 0.1F;
			this.quadSize = size;
			this.phase = random.nextFloat() * Mth.TWO_PI;
			float c = random.nextFloat();
			setColor(Mth.lerp(c, 1.0F, 0.8F), Mth.lerp(c, 0.95F, 0.62F), 1.0F);
		}

		@Override
		public void tick() {
			super.tick();
			if (removed) return;
			float k = (float) age / lifetime;
			float tw = 0.6F + 0.4F * Mth.sin(age * 1.3F + phase);
			quadSize = size * tw * (1.0F - k * 0.4F);
			alpha = (1.0F - k * k) * cameraFade(x, y, z, 0.8);
		}
	}

	public static class Mote extends Base {
		private final float size;
		private final boolean ambient;

		Mote(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, sprites);
			// the arena's ambient motes come with no motion: they drift slowly upward
			this.ambient = xd == 0.0 && yd == 0.0 && zd == 0.0;
			this.xd = ambient ? (random.nextDouble() - 0.5) * 0.01 : xd;
			this.yd = ambient ? 0.004 + random.nextDouble() * 0.01 : yd;
			this.zd = ambient ? (random.nextDouble() - 0.5) * 0.01 : zd;
			this.hasPhysics = false;
			this.friction = ambient ? 0.99F : 0.93F;
			this.gravity = 0.0F;
			this.lifetime = ambient ? 60 + random.nextInt(60) : 30 + random.nextInt(30);
			this.size = 0.04F + random.nextFloat() * 0.06F;
			this.quadSize = size;
			float c = random.nextFloat();
			setColor(Mth.lerp(c, 0.85F, 0.6F), Mth.lerp(c, 0.6F, 0.38F), 1.0F);
		}

		@Override
		public void tick() {
			Vec3 pull = VoidFx.drawIn(x, y, z);
			if (pull == VoidFx.SWALLOWED) {
				remove();
				return;
			}
			if (pull != null) {
				xd += pull.x;
				yd += pull.y;
				zd += pull.z;
			}
			super.tick();
			if (removed) return;
			float k = (float) age / lifetime;
			alpha = Math.min(1.0F, age / 8.0F) * (1.0F - k * k) * (0.7F + 0.3F * Mth.sin(age * 0.5F)) * cameraFade(x, y, z, 1.0);
		}
	}

	public static class Mark extends Base {
		private final float size;

		Mark(ClientLevel level, double x, double y, double z, SpriteSet sprites, boolean locked) {
			super(level, x, y, z, sprites);
			this.hasPhysics = false;
			this.gravity = 0.0F;
			this.friction = 1.0F;
			this.xd = this.yd = this.zd = 0;
			this.lifetime = 7;
			this.roll = this.oRoll = 0.0F;
			this.size = locked ? 0.34F : 0.26F;
			this.quadSize = size;
			if (locked) setColor(1.0F, 0.96F, 1.0F);
			else setColor(0.74F, 0.42F, 1.0F);
		}

		@Override
		public void tick() {
			super.tick();
			if (removed) return;
			float k = (float) age / lifetime;
			quadSize = size * (1.0F - 0.25F * k);
			alpha = 1.0F - k * k;
		}
	}
}
