package net.season6.dragons.client;

import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.Dragons;

/**
 * Frost effects for the ice dragon. All of them glow a little (frost in a dark arena should read as frost, not
 * smoke), and all are tinted from near-white textures:
 * <ul>
 * <li>{@link Blast}: the breath and burst puff. Leaves fast, brakes hard, swells from a tight bright knot into a
 * big icy-blue cloud with an ice crystal in it, then thins out.</li>
 * <li>{@link Shard}: a spinning ice splinter that falls, lands and melts away.</li>
 * <li>{@link Glint}: a twinkling sparkle.</li>
 * <li>{@link Mist}: a slow, low, cold fog that rolls out over the ground.</li>
 * <li>{@link Mark}: a glowing telegraph mark on the ground (where something is about to land).</li>
 * <li>{@link StormFlake}: the long winter's driven snow, steered by {@link WinterFx}: whirled round her, hanging
 * still in the silence, blown outward by the shattering.</li>
 * </ul>
 */
public final class FrostParticles {
	private static final int FULL_BRIGHT = 0xF000F0;

	private FrostParticles() {}

	public static void register() {
		ParticleProviderRegistry reg = ParticleProviderRegistry.getInstance();
		reg.register(Dragons.FROST_BLAST, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Blast(l, x, y, z, xd, yd, zd, sprites));
		reg.register(Dragons.ICE_SHARD, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Shard(l, x, y, z, xd, yd, zd, sprites));
		reg.register(Dragons.FROST_GLINT, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Glint(l, x, y, z, xd, yd, zd, sprites));
		reg.register(Dragons.FROST_MIST, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Mist(l, x, y, z, xd, yd, zd, sprites));
		reg.register(Dragons.FROST_MARK, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Mark(l, x, y, z, sprites, false));
		reg.register(Dragons.FROST_MARK_LOCKED, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new Mark(l, x, y, z, sprites, true));
		reg.register(Dragons.STORM_FLAKE, sprites -> (t, l, x, y, z, xd, yd, zd, r) -> new StormFlake(l, x, y, z, xd, yd, zd, sprites));
	}

	/** 0 right at the camera, 1 from {@code range} blocks on: big puffs fade instead of filling the screen edge to edge. */
	private static float cameraFade(double x, double y, double z, double range) {
		Vec3 camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
		double d = Math.sqrt(camera.distanceToSqr(x, y, z)) / range;
		return d >= 1.0 ? 1.0F : (float) (d * d);
	}

	private abstract static class Frost extends SingleQuadParticle {
		protected float spin;

		Frost(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, sprites.get(level.getRandom()));
			this.xd = xd;
			this.yd = yd;
			this.zd = zd;
			this.roll = this.oRoll = random.nextFloat() * Mth.TWO_PI;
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

	public static class Blast extends Frost {
		private final float startSize, endSize, peak;

		Blast(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, xd, yd, zd, sprites);
			this.hasPhysics = true;
			this.friction = 0.9F;
			this.gravity = -0.03F;
			this.lifetime = 15 + random.nextInt(11);
			this.startSize = 0.18F + random.nextFloat() * 0.14F;
			this.endSize = 1.3F + random.nextFloat() * 1.1F;
			this.peak = 0.78F + random.nextFloat() * 0.17F;
			this.spin = (random.nextFloat() - 0.5F) * 0.16F;
			this.quadSize = startSize;
			this.alpha = 0.0F;
			tint(0.0F);
		}

		private void tint(float k) {
			// white-hot frost at the mouth, glacier blue as it spreads
			setColor(Mth.lerp(k, 0.93F, 0.55F), Mth.lerp(k, 0.98F, 0.82F), 1.0F);
		}

		@Override
		public void tick() {
			super.tick();
			if (removed) return;
			float k = (float) age / lifetime;
			float grow = 1.0F - (1.0F - k) * (1.0F - k);
			quadSize = startSize + (endSize - startSize) * grow;
			alpha = peak * Math.min(1.0F, age / 2.0F) * (1.0F - k * k) * cameraFade(x, y, z, 1.2 + quadSize);
			tint(Math.min(1.0F, k * 1.4F));
			spin *= 0.95F;
		}

		@Override
		public int getLightCoords(float partialTick) {
			return FULL_BRIGHT;
		}
	}

	public static class Shard extends Frost {
		private static final int MELT = 8;

		Shard(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, xd, yd, zd, sprites);
			this.hasPhysics = true;
			this.friction = 0.97F;
			this.gravity = 0.9F;
			this.lifetime = 26 + random.nextInt(22);
			this.quadSize = 0.06F + random.nextFloat() * 0.11F;
			this.spin = (random.nextFloat() - 0.5F) * 0.6F;
			float b = 0.88F + random.nextFloat() * 0.12F;
			setColor(b * (0.86F + random.nextFloat() * 0.14F), b, 1.0F);
			this.alpha = 1.0F;
		}

		@Override
		public void tick() {
			super.tick();
			if (removed) return;
			if (onGround) {
				spin = 0.0F;
				if (age < lifetime - MELT) age = lifetime - MELT;
			}
			alpha = Math.min(1.0F, (lifetime - age) / (float) MELT);
		}

		@Override
		public int getLightCoords(float partialTick) {
			int packed = super.getLightCoords(partialTick);
			return (packed & 0xFFFF0000) | Math.max(packed & 0xFFFF, 13 << 4);
		}
	}

	public static class Glint extends Frost {
		private final float size, phase;

		Glint(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, xd, yd, zd, sprites);
			this.hasPhysics = false;
			this.friction = 0.9F;
			this.gravity = 0.0F;
			this.lifetime = 8 + random.nextInt(12);
			this.size = 0.08F + random.nextFloat() * 0.14F;
			this.phase = random.nextFloat() * Mth.TWO_PI;
			this.roll = this.oRoll = 0.0F;
			float c = random.nextFloat();
			setColor(Mth.lerp(c, 1.0F, 0.68F), Mth.lerp(c, 1.0F, 0.9F), 1.0F);
		}

		@Override
		public void tick() {
			super.tick();
			if (removed) return;
			float k = (float) age / lifetime;
			float twinkle = 0.6F + 0.4F * Mth.sin(age * 1.7F + phase);
			quadSize = size * Mth.sin(k * Mth.PI) * twinkle + 0.01F;
			alpha = Math.min(1.0F, Mth.sin(k * Mth.PI) * 1.3F);
		}

		@Override
		public int getLightCoords(float partialTick) {
			return FULL_BRIGHT;
		}
	}

	public static class Mist extends Frost {
		private final float startSize, endSize, peak;

		Mist(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, xd, yd, zd, sprites);
			this.hasPhysics = true;
			this.friction = 0.94F;
			this.gravity = -0.02F;
			this.lifetime = 40 + random.nextInt(32);
			this.startSize = 0.8F + random.nextFloat() * 0.5F;
			this.endSize = 2.2F + random.nextFloat() * 1.4F;
			this.peak = 0.3F + random.nextFloat() * 0.14F;
			this.spin = (random.nextFloat() - 0.5F) * 0.02F;
			this.quadSize = startSize;
			this.alpha = 0.0F;
			float c = 0.9F + random.nextFloat() * 0.1F;
			setColor(0.8F * c, 0.91F * c, 1.0F);
		}

		@Override
		public void tick() {
			super.tick();
			if (removed) return;
			float k = (float) age / lifetime;
			quadSize = startSize + (endSize - startSize) * Math.min(1.0F, k * 1.6F);
			alpha = peak * Math.min(1.0F, age / 6.0F) * (1.0F - k) * (1.0F - k * 0.3F) * cameraFade(x, y, z, 1.0 + quadSize);
		}

		@Override
		public int getLightCoords(float partialTick) {
			int packed = super.getLightCoords(partialTick);
			return (packed & 0xFFFF0000) | Math.max(packed & 0xFFFF, 11 << 4);
		}
	}

	/**
	 * A telegraph mark: a glowing frost sparkle sitting still just above the ground for a few ticks (the server
	 * re-sends the ring every 3-4 ticks). Full bright so it reads in the dark arena and on white snow.
	 */
	public static class Mark extends Frost {
		private final float size;

		Mark(ClientLevel level, double x, double y, double z, SpriteSet sprites, boolean locked) {
			super(level, x, y, z, 0, 0, 0, sprites);
			this.hasPhysics = false;
			this.gravity = 0.0F;
			this.friction = 1.0F;
			this.xd = this.yd = this.zd = 0;
			this.lifetime = 7;
			this.roll = this.oRoll = 0.0F;
			this.size = locked ? 0.34F : 0.24F;
			this.quadSize = size;
			if (locked) setColor(1.0F, 1.0F, 1.0F);
			else setColor(0.38F, 0.82F, 1.0F);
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

	/**
	 * Driven snow. While the storm blows it whirls round the eye of the storm ({@link WinterFx#eyeX}, eyeZ) and falls;
	 * in the stillness it hangs where it is and stops ageing; when the cocoon shatters a shock wave runs outward from it
	 * at {@link WinterFx#WAVE_SPEED} blocks a tick and flings each flake away as it passes.
	 */
	public static class StormFlake extends Frost {
		private final float size, speed, lift;
		private boolean blown;

		StormFlake(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, xd, yd, zd, sprites);
			this.hasPhysics = false;
			this.friction = 1.0F;
			this.gravity = 0.0F;
			this.lifetime = 34 + random.nextInt(30);
			this.size = 0.07F + random.nextFloat() * 0.12F;
			this.speed = 0.55F + random.nextFloat() * 0.75F;
			this.lift = (random.nextFloat() - 0.6F) * 0.12F;
			this.spin = (random.nextFloat() - 0.5F) * 0.5F;
			this.quadSize = size;
			this.alpha = 0.0F;
			float c = 0.92F + random.nextFloat() * 0.08F;
			setColor(c, c, 1.0F);
		}

		@Override
		public void tick() {
			switch (WinterFx.mode) {
				case WinterFx.STILL -> {
					xd = yd = zd = 0.0;
					age--; // hangs in the air, doesn't age
				}
				case WinterFx.BURST -> {
					double dx = x - WinterFx.burstX, dy = y - WinterFx.burstY, dz = z - WinterFx.burstZ, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
					if (!blown && d <= WinterFx.burstRadius()) {
						blown = true;
						double v = (0.7 + 1.5 * Math.max(0.0, 1.0 - d / 45.0)) * (0.8 + random.nextDouble() * 0.4) / Math.max(0.5, d);
						xd = dx * v;
						yd = dy * v * 0.6 + 0.05;
						zd = dz * v;
						friction = 0.94F;
						age = Math.max(age, lifetime - 24);
					}
				}
				default -> {
					if (!blown) {
						// whirled round the eye of the storm, a little inward, gusting, falling
						double dx = x - WinterFx.eyeX, dz = z - WinterFx.eyeZ, d = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
						double gust = 1.0 + 0.35 * Mth.sin(age * 0.37F + (float) d);
						double wx = -dz / d * speed * gust - dx / d * 0.12, wz = dx / d * speed * gust - dz / d * 0.12;
						xd += (wx - xd) * 0.25;
						zd += (wz - zd) * 0.25;
						yd += (-0.14 + lift - yd) * 0.25;
					}
				}
			}
			float turn = spin;
			if (WinterFx.mode == WinterFx.STILL) spin = 0.0F;
			super.tick();
			spin = turn;
			if (removed) return;
			alpha = 0.9F * Math.min(1.0F, age / 4.0F) * Math.min(1.0F, (lifetime - age) / 8.0F);
			quadSize = size;
		}

		@Override
		public int getLightCoords(float partialTick) {
			int packed = super.getLightCoords(partialTick);
			return (packed & 0xFFFF0000) | Math.max(packed & 0xFFFF, 12 << 4);
		}
	}
}
