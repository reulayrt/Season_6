package net.season6.dragons.client;

import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.Mth;
import net.season6.dragons.Dragons;

/**
 * Mythrax's lightning bits, all full-bright and yellow-white:
 * <ul>
 * <li>{@link Spark}: a tiny hot spark that shoots off, flickers and dies within half a second.</li>
 * <li>{@link ArcGlow}: a crackle of little arcs round a glow, a new shape every tick, gone in a few ticks.</li>
 * <li>{@link Mark}: a glowing telegraph mark on the ground (yellow; white once locked).</li>
 * </ul>
 */
public final class StormParticles {
	private static final int FULL_BRIGHT = 0xF000F0;

	private StormParticles() {}

	public static void register() {
		ParticleProviderRegistry reg = ParticleProviderRegistry.getInstance();
		reg.register(Dragons.SPARK, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Spark(l, x, y, z, xd, yd, zd, sprites));
		reg.register(Dragons.ARC_GLOW, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new ArcGlow(l, x, y, z, sprites));
		reg.register(Dragons.STORM_MARK, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Mark(l, x, y, z, sprites, false));
		reg.register(Dragons.STORM_MARK_LOCKED, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Mark(l, x, y, z, sprites, true));
	}

	/** 0 right at the camera, 1 from {@code range} blocks on (a glow at the camera would fill the screen with big pixels). */
	private static float cameraFade(double x, double y, double z, double range) {
		net.minecraft.world.phys.Vec3 camera = net.minecraft.client.Minecraft.getInstance().gameRenderer.mainCamera().position();
		double d = Math.sqrt(camera.distanceToSqr(x, y, z)) / range;
		return (float) Mth.clamp(d * d, 0.0, 1.0);
	}

	private abstract static class Storm extends SingleQuadParticle {
		Storm(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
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

	public static class Spark extends Storm {
		private final float size;

		Spark(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, sprites);
			this.xd = xd + (random.nextDouble() - 0.5) * 0.05;
			this.yd = yd + (random.nextDouble() - 0.5) * 0.05;
			this.zd = zd + (random.nextDouble() - 0.5) * 0.05;
			this.hasPhysics = true;
			this.friction = 0.86F;
			this.gravity = 0.35F;
			this.lifetime = 5 + random.nextInt(8);
			this.size = 0.05F + random.nextFloat() * 0.07F;
			this.quadSize = size;
			this.roll = this.oRoll = random.nextFloat() * Mth.TWO_PI;
			float c = random.nextFloat();
			setColor(1.0F, Mth.lerp(c, 1.0F, 0.88F), Mth.lerp(c, 0.85F, 0.35F));
		}

		@Override
		public void tick() {
			super.tick();
			if (removed) return;
			float k = (float) age / lifetime;
			quadSize = size * (1.0F - k * 0.6F) * (random.nextFloat() < 0.25F ? 0.4F : 1.0F);
			alpha = 1.0F - k * k;
		}
	}

	public static class ArcGlow extends Storm {
		private final SpriteSet sprites;
		private final float size;

		ArcGlow(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
			super(level, x, y, z, sprites);
			this.sprites = sprites;
			this.hasPhysics = false;
			this.gravity = 0.0F;
			this.xd = this.yd = this.zd = 0;
			this.lifetime = 3 + random.nextInt(4);
			this.size = 0.35F + random.nextFloat() * 0.55F;
			this.quadSize = size;
			setColor(1.0F, 0.95F, 0.6F);
		}

		@Override
		public void tick() {
			super.tick();
			if (removed) return;
			setSprite(sprites.get(random));
			roll = oRoll = random.nextFloat() * Mth.TWO_PI;
			quadSize = size * (0.8F + random.nextFloat() * 0.4F);
			alpha = (random.nextFloat() < 0.2F ? 0.35F : 0.95F) * cameraFade(x, y, z, 1.5 + quadSize);
		}
	}

	public static class Mark extends Storm {
		private final float size;

		Mark(ClientLevel level, double x, double y, double z, SpriteSet sprites, boolean locked) {
			super(level, x, y, z, sprites);
			this.hasPhysics = false;
			this.gravity = 0.0F;
			this.friction = 1.0F;
			this.xd = this.yd = this.zd = 0;
			this.lifetime = 7;
			this.roll = this.oRoll = 0.0F;
			this.size = locked ? 0.34F : 0.25F;
			this.quadSize = size;
			if (locked) setColor(1.0F, 1.0F, 1.0F);
			else setColor(1.0F, 0.86F, 0.22F);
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
