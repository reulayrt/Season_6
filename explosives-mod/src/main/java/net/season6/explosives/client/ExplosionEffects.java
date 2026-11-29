package net.season6.explosives.client;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.season6.explosives.ExplosionFxPayload;
import net.season6.explosives.ExplosiveTier;
import net.season6.explosives.Explosives;

/**
 * Client-side explosion animations, escalating with the tier:
 *   Super TNT  vanilla boom, scattered, with diamond-blue sparks
 *   C4         white flash, fireball, dust ring, sparks, smoke column, screen flash + shake up close
 *   Grenade    bigger and longer: chained secondary blasts, double shockwave, sonic boom, embers
 *   Bomb       blinding flash, a fireball 70 blocks across, a ground shockwave racing out past 150
 *              blocks, condensation dome, debris, rolling thunder that arrives at the speed of sound,
 *              a shake that arrives with the blast wave, and the mushroom cloud (MushroomCloud)
 * Particles are spawned straight into the particle engine so they show at any distance.
 */
public final class ExplosionEffects {
	/** Speed of sound in blocks per tick (343 m/s). */
	private static final double SOUND_SPEED = 17.0;

	private static final List<Blast> ACTIVE = new ArrayList<>();
	private static float flash, flashPrev;
	private static int flashColor = 0xFFFFFFFF;
	private static float shake, shakePrev;
	private static final List<float[]> PENDING_SHAKES = new ArrayList<>(); // {delay ticks, strength}

	public static void onPayload(ExplosionFxPayload payload) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		ExplosiveTier tier = ExplosiveTier.byId(payload.tier());
		Vec3 center = payload.pos();
		double dist = mc.gameRenderer.mainCamera().position().distanceTo(center);
		ACTIVE.add(new Blast(tier, center, mc.level));
		playSounds(tier, center, dist);
		switch (tier) {
			case SUPER_TNT -> addShake(0, 0.25F * falloff(dist, 6, 40));
			case C4 -> {
				addFlash(0.4F * falloff(dist, 12, 64), 0xFFFFF4E0);
				addShake(0, 0.6F * falloff(dist, 10, 80));
			}
			case GRENADE -> {
				addFlash(0.7F * falloff(dist, 20, 160), 0xFFFFF0D0);
				addShake((int) (dist / 14.0), 1.0F * falloff(dist, 16, 220));
			}
			case BOMB -> {
				addFlash(1.0F * falloff(dist, 300, 2000), 0xFFFFFBEE);
				addShake((int) (dist / 10.0), 1.0F * falloff(dist, 120, 1200));
			}
		}
	}

	public static void tick(Minecraft mc) {
		flashPrev = flash;
		shakePrev = shake;
		if (mc.isPaused()) return;
		flash = Math.max(0.0F, flash - 0.045F);
		shake *= 0.94F;
		if (shake < 0.01F) shake = 0.0F;
		for (Iterator<float[]> it = PENDING_SHAKES.iterator(); it.hasNext(); ) {
			float[] s = it.next();
			if (--s[0] <= 0) {
				shake = Math.min(1.5F, Math.max(shake, s[1]));
				it.remove();
			}
		}
		if (ACTIVE.isEmpty()) return;
		ClientLevel level = mc.level;
		for (Iterator<Blast> it = ACTIVE.iterator(); it.hasNext(); ) {
			Blast blast = it.next();
			if (blast.level != level || !blast.tick()) it.remove();
		}
	}

	public static void clear() {
		ACTIVE.clear();
		PENDING_SHAKES.clear();
		flash = flashPrev = shake = shakePrev = 0.0F;
	}

	/** Camera shake in degrees for this frame (CameraMixin). */
	public static float shakeAmount(float partialTick) {
		return Mth.lerp(partialTick, shakePrev, shake);
	}

	/** White-out overlay (HUD). */
	public static void renderFlash(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float f = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), flashPrev, flash);
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null) {
			f = Math.max(f, MushroomCloud.flashAt(mc.gameRenderer.mainCamera().position()) * 0.85F);
		}
		if (f <= 0.003F) return;
		int alpha = (int) (Mth.clamp(f, 0.0F, 1.0F) * 255);
		graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), ARGB.color(alpha, flashColor));
	}

	private static void addFlash(float amount, int color) {
		if (amount <= flash) return;
		flash = flashPrev = Math.min(1.0F, amount);
		flashColor = color;
	}

	private static void addShake(int delayTicks, float strength) {
		if (strength <= 0.01F) return;
		if (delayTicks <= 0) shake = Math.min(1.5F, Math.max(shake, strength));
		else PENDING_SHAKES.add(new float[] {delayTicks, strength});
	}

	/** 1 within {@code full} blocks, falling to 0 at {@code none}. */
	private static float falloff(double dist, double full, double none) {
		if (dist <= full) return 1.0F;
		if (dist >= none) return 0.0F;
		double t = (dist - full) / (none - full);
		return (float) ((1.0 - t) * (1.0 - t));
	}

	// ------------------------------------------------------------------ sound

	private static void playSounds(ExplosiveTier tier, Vec3 center, double dist) {
		int delay = (int) (dist / SOUND_SPEED);
		switch (tier) {
			case SUPER_TNT -> sound(SoundEvents.GENERIC_EXPLODE.value(), center, dist, 200, 1.0F, 0.75F, delay);
			case C4 -> {
				sound(SoundEvents.GENERIC_EXPLODE.value(), center, dist, 320, 1.0F, 0.6F, delay);
				sound(SoundEvents.LIGHTNING_BOLT_IMPACT, center, dist, 260, 0.9F, 0.7F, delay);
			}
			case GRENADE -> {
				sound(SoundEvents.GENERIC_EXPLODE.value(), center, dist, 600, 1.0F, 0.5F, delay);
				sound(SoundEvents.GENERIC_EXPLODE.value(), center, dist, 600, 0.8F, 0.75F, delay + 2);
				sound(SoundEvents.WARDEN_SONIC_BOOM, center, dist, 400, 1.0F, 0.6F, delay);
				sound(SoundEvents.LIGHTNING_BOLT_THUNDER, center, dist, 800, 0.7F, 0.9F, delay + 4);
			}
			case BOMB -> {
				sound(SoundEvents.GENERIC_EXPLODE.value(), center, dist, 3000, 1.0F, 0.5F, delay);
				sound(SoundEvents.WITHER_SPAWN, center, dist, 3000, 1.0F, 0.5F, delay);
				sound(SoundEvents.WARDEN_SONIC_BOOM, center, dist, 2000, 1.0F, 0.5F, delay);
				sound(SoundEvents.LIGHTNING_BOLT_THUNDER, center, dist, 4000, 1.0F, 0.5F, delay + 3);
				sound(SoundEvents.LIGHTNING_BOLT_THUNDER, center, dist, 4000, 0.8F, 0.6F, delay + 25);
				sound(SoundEvents.GENERIC_EXPLODE.value(), center, dist, 3000, 0.6F, 0.5F, delay + 40);
				sound(SoundEvents.LIGHTNING_BOLT_THUNDER, center, dist, 4000, 0.6F, 0.55F, delay + 70);
				sound(SoundEvents.LIGHTNING_BOLT_THUNDER, center, dist, 4000, 0.4F, 0.5F, delay + 120);
			}
		}
	}

	/** A non-positional sound whose volume falls off over {@code range} blocks, started {@code delay} ticks late. */
	private static void sound(SoundEvent event, Vec3 center, double dist, double range, float volume, float pitch, int delay) {
		if (dist >= range) return;
		float v = volume * (float) Math.max(0.08, 1.0 - dist / range);
		SimpleSoundInstance instance = new SimpleSoundInstance(event.location(), SoundSource.BLOCKS, v, pitch,
				SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE, 0.0, 0.0, 0.0, true);
		Minecraft.getInstance().getSoundManager().playDelayed(instance, Math.max(0, delay));
	}

	// ------------------------------------------------------------------ particles

	/** One explosion's animation, a few ticks to ten seconds long. */
	private static final class Blast {
		final ExplosiveTier tier;
		final Vec3 c;
		final ClientLevel level;
		final RandomSource rng = RandomSource.create();
		final float q;
		final float r;
		int age;

		Blast(ExplosiveTier tier, Vec3 center, ClientLevel level) {
			this.tier = tier;
			this.c = center;
			this.level = level;
			this.r = tier.radius();
			ParticleStatus status = Minecraft.getInstance().options.particles().get();
			this.q = status == ParticleStatus.ALL ? 1.0F : status == ParticleStatus.DECREASED ? 0.5F : 0.25F;
		}

		/** Returns false when finished. */
		boolean tick() {
			switch (tier) {
				case SUPER_TNT -> superTnt();
				case C4 -> c4();
				case GRENADE -> grenade();
				case BOMB -> bomb();
			}
			return ++age < switch (tier) {
				case SUPER_TNT -> 12;
				case C4 -> 40;
				case GRENADE -> 80;
				case BOMB -> 220;
			};
		}

		private void superTnt() {
			if (age == 0) {
				for (int i = 0; i < 5; i++) vanilla(ParticleTypes.EXPLOSION_EMITTER, inSphere(r * 0.45), Vec3.ZERO);
				vanilla(ColorParticleOption.create(ParticleTypes.FLASH, 0xFF9AF4FF), c, Vec3.ZERO);
				fireballs(n(30), c, 0.25, 0.6, 1.0F, 2.0F, 10, 18);
				for (int i = 0; i < n(40); i++) vanilla(ParticleTypes.ELECTRIC_SPARK, c, randomDir(0.4 + rng.nextDouble() * 0.6, true));
				for (int i = 0; i < n(16); i++) vanilla(ParticleTypes.END_ROD, c, randomDir(0.15 + rng.nextDouble() * 0.25, true));
			}
			if (age >= 2 && age < 10) smoke(n(3), c, r * 0.4, 1.5F, 3.0F, 50, 80, 0.3F, 0.0F);
		}

		private void c4() {
			if (age == 0) {
				vanilla(ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFFFF), c, Vec3.ZERO);
				glowCore(n(6), 5.0F, 7.0F, 6);
				fireballs(n(90), c, 0.35, 1.0, 1.5F, 3.5F, 14, 28);
				ring(n(56), c.y + 0.6, 1.1, 1.5F, 16, 0.75F);
				for (int i = 0; i < 4; i++) vanilla(ParticleTypes.EXPLOSION_EMITTER, inSphere(r * 0.3), Vec3.ZERO);
				sparks(n(60), n(40), 0, 0.9);
			}
			if (age >= 1 && age <= 6) {
				vanilla(ParticleTypes.EXPLOSION_EMITTER, inSphere(r * 0.5), Vec3.ZERO);
				fireballs(n(6), inSphere(r * 0.4), 0.1, 0.4, 1.5F, 3.0F, 12, 20);
			}
			if (age < 30) smoke(n(4), c, 3.0, 2.0F, 4.0F, 60, 90, 0.32F, age < 8 ? 0.8F : 0.0F);
		}

		private void grenade() {
			if (age == 0) {
				for (int i = 0; i < 3; i++) vanilla(ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFFFF), inSphere(3), Vec3.ZERO);
				glowCore(n(10), 10.0F, 14.0F, 8);
				fireballs(n(180), c, 0.6, 1.8, 3.0F, 6.0F, 18, 36);
				ring(n(90), c.y + 0.8, 2.2, 2.5F, 22, 0.8F);
				vanilla(ParticleTypes.SONIC_BOOM, c.add(0, 1, 0), Vec3.ZERO);
				for (int i = 0; i < 8; i++) vanilla(ParticleTypes.EXPLOSION_EMITTER, inSphere(r * 0.4), Vec3.ZERO);
				sparks(n(120), n(80), n(60), 1.4);
				for (int i = 0; i < n(40); i++) vanilla(ParticleTypes.END_ROD, c, randomDir(0.2 + rng.nextDouble() * 0.5, true));
			}
			if (age == 3) ring(n(60), c.y + 0.6, 1.5, 3.0F, 26, 0.6F);
			if (age >= 1 && age <= 14) {
				vanilla(ParticleTypes.EXPLOSION_EMITTER, inSphere(r * 0.6), Vec3.ZERO);
				fireballs(n(8), inSphere(r * 0.5), 0.1, 0.5, 2.5F, 5.0F, 14, 24);
			}
			if (age < 60) smoke(n(6), c, 5.0, 3.0F, 6.0F, 80, 140, 0.3F, age < 12 ? 1.0F : 0.0F);
		}

		private void bomb() {
			if (age == 0) {
				glowCore(n(30), 30.0F, 45.0F, 12);
				for (int i = 0; i < 6; i++) vanilla(ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFFFF), inSphere(12), Vec3.ZERO);
				// Ground shockwave and the condensation dome.
				ring(n(320), c.y + 1.5, 4.0, 6.0F, 45, 0.8F);
				for (int i = 0; i < n(180); i++) {
					Vec3 dir = randomDir(1.0, true);
					fx(Explosives.BILLOW, c.add(dir.scale(20)), dir.scale(2.6), 7.0F, 26, 0.55F, 0.93F, 0.93F, 0.95F, 0.0F, 0.9F);
				}
			}
			if (age == 4) ring(n(200), c.y + 1.0, 2.8, 4.5F, 50, 0.65F);
			if (age < 20) {
				// The fireball swells to ~70 blocks across.
				double radius = 8 + 3.0 * age;
				for (int i = 0; i < n(40); i++) {
					Vec3 dir = randomDir(1.0, true);
					Particle p = fx(Explosives.FIREBALL, c.add(dir.scale(radius)), dir.scale(0.5), 8.0F + rng.nextFloat() * 8.0F, 20 + rng.nextInt(20), 1.0F, 1, 1, 1, -0.4F, 0.9F);
					if (p instanceof FxParticle f) f.grow(2.0F);
				}
			}
			if (age < 10) sparks(n(40), n(30), n(20), 3.0);
			if (age < 30) {
				for (int i = 0; i < 3; i++) vanilla(ParticleTypes.EXPLOSION_EMITTER, inSphere(40), Vec3.ZERO);
			}
			if (age < 200 && age % 2 == 0) {
				// Dust thrown up around ground zero.
				smoke(n(4), c, 60.0, 6.0F, 12.0F, 120, 200, 0.42F, 0.0F);
			}
		}

		// ---- building blocks

		private int n(int count) {
			return Math.max(1, (int) (count * q));
		}

		private void glowCore(int count, float minSize, float maxSize, int life) {
			for (int i = 0; i < count; i++) {
				fx(Explosives.FIREBALL, inSphere(r * 0.08), Vec3.ZERO, minSize + rng.nextFloat() * (maxSize - minSize), life + rng.nextInt(4),
						1.0F, 1, 1, 1, 0.0F, 0.8F);
			}
		}

		private void fireballs(int count, Vec3 at, double minSpeed, double maxSpeed, float minSize, float maxSize, int minLife, int maxLife) {
			for (int i = 0; i < count; i++) {
				Vec3 v = randomDir(minSpeed + rng.nextDouble() * (maxSpeed - minSpeed), true);
				fx(Explosives.FIREBALL, at, v, minSize + rng.nextFloat() * (maxSize - minSize), minLife + rng.nextInt(maxLife - minLife + 1),
						1.0F, 1, 1, 1, -0.25F, 0.86F);
			}
		}

		/** Dust ring racing outward along the ground. */
		private void ring(int count, double y, double speed, float size, int life, float alpha) {
			for (int i = 0; i < count; i++) {
				double ang = rng.nextDouble() * Mth.TWO_PI;
				double s = speed * (0.85 + rng.nextDouble() * 0.3);
				Vec3 at = new Vec3(c.x + Math.cos(ang) * 1.5, y + rng.nextDouble() * size * 0.4, c.z + Math.sin(ang) * 1.5);
				float shade = 0.7F + rng.nextFloat() * 0.15F;
				fx(Explosives.SHOCKWAVE, at, new Vec3(Math.cos(ang) * s, 0.02, Math.sin(ang) * s), size * (0.8F + rng.nextFloat() * 0.4F), life,
						alpha, shade * 1.05F, shade, shade * 0.88F, 0.0F, 0.975F);
			}
		}

		private void smoke(int count, Vec3 at, double spread, float minSize, float maxSize, int minLife, int maxLife, float grey, float heat) {
			for (int i = 0; i < count; i++) {
				Vec3 pos = at.add((rng.nextDouble() - 0.5) * 2 * spread, rng.nextDouble() * spread * 0.5, (rng.nextDouble() - 0.5) * 2 * spread);
				Vec3 vel = new Vec3((rng.nextDouble() - 0.5) * 0.1, 0.15 + rng.nextDouble() * 0.25, (rng.nextDouble() - 0.5) * 0.1);
				float g = grey * (0.85F + rng.nextFloat() * 0.3F);
				Particle p = fx(Explosives.BILLOW, pos, vel, minSize + rng.nextFloat() * (maxSize - minSize), minLife + rng.nextInt(maxLife - minLife + 1),
						0.75F, g * 1.05F, g, g * 0.95F, -0.12F, 0.93F);
				if (heat > 0 && p instanceof BillowParticle b) b.hot(heat);
			}
		}

		private void sparks(int lava, int fireworks, int electric, double speed) {
			for (int i = 0; i < lava; i++) vanilla(ParticleTypes.LAVA, inSphere(r * 0.2), Vec3.ZERO);
			for (int i = 0; i < fireworks; i++) vanilla(ParticleTypes.FIREWORK, c, randomDir(speed * (0.3 + rng.nextDouble() * 0.7), true));
			for (int i = 0; i < electric; i++) vanilla(ParticleTypes.ELECTRIC_SPARK, c, randomDir(speed * (0.3 + rng.nextDouble() * 0.7), true));
		}

		private Vec3 randomDir(double speed, boolean upward) {
			double x = rng.nextGaussian(), y = rng.nextGaussian(), z = rng.nextGaussian();
			double len = Math.sqrt(x * x + y * y + z * z);
			if (len < 1.0E-6) return new Vec3(0, speed, 0);
			x /= len; y /= len; z /= len;
			if (upward && y < 0) y *= -0.35; // a ground blast throws up and out, not into the ground
			return new Vec3(x * speed, y * speed, z * speed);
		}

		private Vec3 inSphere(double radius) {
			double s = Math.cbrt(rng.nextDouble()) * radius;
			return c.add(randomDir(s, true));
		}

		private void vanilla(ParticleOptions options, Vec3 at, Vec3 v) {
			Minecraft.getInstance().particleEngine.createParticle(options, at.x, at.y, at.z, v.x, v.y, v.z);
		}

		private Particle fx(ParticleOptions type, Vec3 at, Vec3 v, float size, int life, float alpha, float red, float green, float blue,
				float buoyancy, float drag) {
			Particle p = Minecraft.getInstance().particleEngine.createParticle(type, at.x, at.y, at.z, v.x, v.y, v.z);
			if (p instanceof FxParticle f) {
				f.size(size).life(life).alpha(alpha).buoyancy(buoyancy).drag(drag);
				if (!(p instanceof FireballParticle)) f.tint(red, green, blue);
			}
			return p;
		}
	}

	private ExplosionEffects() {}
}
