package net.season6.explosives.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.season6.explosives.CloudTimeline;
import net.season6.explosives.Explosives;
import net.season6.explosives.MushroomCloudPayload;

/**
 * A Bomb's mushroom cloud: a few thousand big smoke puffs placed every tick on a procedural shape
 * that rises until the cap tops out 512 blocks above the bomb (CloudTimeline), with a rolling
 * toroidal cap, a flared stem, a ground-hugging base surge and a glowing core that cools from
 * fireball orange to grey. After 90 s puffs thin out one by one; by 2 minutes it's gone. While it
 * stands, the ground underneath is dark (MushroomCloud.darknessAt → ClientLevelMixin/SkyRendererMixin).
 */
public final class MushroomCloud {
	enum Role { CAP, DOME, STEM, SKIRT, EMBER }

	private static final List<MushroomCloud> CLOUDS = new ArrayList<>();

	private final ClientLevel level;
	private final Vec3 base;
	private final long seed;
	private int age;
	private boolean gone;

	private MushroomCloud(ClientLevel level, Vec3 base, int age, long seed) {
		this.level = level;
		this.base = base;
		this.age = age;
		this.seed = seed;
	}

	public static void onPayload(MushroomCloudPayload payload) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) return;
		for (MushroomCloud cloud : CLOUDS) {
			if (cloud.seed == payload.seed() && cloud.level == level) {
				cloud.age = payload.age();
				return;
			}
		}
		if (payload.age() >= CloudTimeline.LIFETIME) return;
		MushroomCloud cloud = new MushroomCloud(level, payload.pos(), payload.age(), payload.seed());
		CLOUDS.add(cloud);
		cloud.spawnPuffs();
	}

	public static void tickAll(Minecraft minecraft) {
		if (CLOUDS.isEmpty()) return;
		ClientLevel level = minecraft.level;
		CLOUDS.removeIf(c -> {
			if (c.level != level || ++c.age >= CloudTimeline.LIFETIME) {
				c.gone = true;
				return true;
			}
			return false;
		});
	}

	/** How dark the sky is at this spot because of standing clouds (0..1). */
	public static float darknessAt(Vec3 pos) {
		float d = 0.0F;
		for (MushroomCloud c : CLOUDS) {
			double dx = pos.x - c.base.x, dz = pos.z - c.base.z;
			d = Math.max(d, CloudTimeline.darknessAt(c.age, Math.sqrt(dx * dx + dz * dz)));
		}
		return d;
	}

	/** The detonation flash lighting up the sky (0..1), fading with distance. */
	public static float flashAt(Vec3 pos) {
		float f = 0.0F;
		for (MushroomCloud c : CLOUDS) {
			float flash = CloudTimeline.flash(c.age);
			if (flash <= 0) continue;
			double dist = pos.distanceTo(c.base);
			float falloff = (float) Mth.clamp(1.0 - (dist - 300.0) / 1700.0, 0.0, 1.0);
			f = Math.max(f, flash * falloff);
		}
		return f;
	}

	public static void clear() {
		CLOUDS.forEach(c -> c.gone = true);
		CLOUDS.clear();
	}

	boolean isGone() {
		return gone;
	}

	// ------------------------------------------------------------------ spawning

	private void spawnPuffs() {
		ParticleStatus status = Minecraft.getInstance().options.particles().get();
		float q = status == ParticleStatus.ALL ? 1.0F : status == ParticleStatus.DECREASED ? 0.7F : 0.45F;
		RandomSource rng = RandomSource.create(seed);
		spawn(Role.CAP, (int) (820 * q), rng);
		spawn(Role.DOME, (int) (300 * q), rng);
		spawn(Role.STEM, (int) (460 * q), rng);
		spawn(Role.SKIRT, (int) (260 * q), rng);
		if (age < 360) spawn(Role.EMBER, (int) (240 * q), rng);
	}

	private void spawn(Role role, int count, RandomSource rng) {
		var engine = Minecraft.getInstance().particleEngine;
		for (int i = 0; i < count; i++) {
			Particle p = engine.createParticle(Explosives.CLOUD_PUFF, base.x, base.y, base.z, 0, 0, 0);
			if (!(p instanceof CloudPuffParticle puff)) return;
			puff.cloud = this;
			puff.role = role;
			puff.u = rng.nextFloat();
			puff.v = rng.nextFloat();
			puff.w = rng.nextFloat();
			puff.phase = rng.nextFloat();
			puff.sizeFactor = 0.75F + rng.nextFloat() * 0.5F;
			puff.shade = 0.88F + rng.nextFloat() * 0.24F;
			puff.setLifetime(CloudTimeline.LIFETIME - age + 5);
			place(puff);
			puff.snap();
		}
	}

	// ------------------------------------------------------------------ shape

	/** Put a puff where it belongs on the cloud right now and set its colour, alpha and size. */
	void place(CloudPuffParticle p) {
		double a = age;
		double rise = CloudTimeline.rise(a);
		double capY = CloudTimeline.capHeight(a);
		double capT = CloudTimeline.capThickness(a);
		double capR = CloudTimeline.capRadius(a);
		double theta = p.u * Mth.TWO_PI + a * 0.0006 * (p.phase - 0.3);
		double x, y, z;
		float alpha, size, r, g, b;
		// Hot interior early on: cap smoke glows dull red, then cools to grey-brown.
		float heat = (float) Mth.clamp(1.0 - a / 420.0, 0.0, 1.0);
		float baseGrey = 0.40F * p.shade;
		switch (p.role) {
			case CAP -> {
				// Torus rolling outward over the top and down the outside.
				double major = capR * 0.6;
				double minor = capR * 0.42;
				double phi = p.v * Mth.TWO_PI - a * 0.0045;
				double fill = 0.35 + 0.65 * Math.sqrt(p.w);
				double radial = major + Math.cos(phi) * minor * fill;
				double vert = Math.sin(phi) * capT * fill;
				x = Math.cos(theta) * radial;
				z = Math.sin(theta) * radial;
				y = capY + vert;
				float topLight = (float) (0.72 + 0.4 * (Math.sin(phi) * 0.5 + 0.5));
				r = baseGrey * topLight * 1.08F; g = baseGrey * topLight; b = baseGrey * topLight * 0.92F;
				size = (float) ((15 + 11 * p.sizeFactor) * (0.45 + 0.55 * rise));
				alpha = 0.88F;
			}
			case DOME -> {
				// Fills the torus' hole from above so the cap reads as a solid dome.
				double s = Math.sqrt(p.v) * 0.7;
				x = Math.cos(theta) * s * capR;
				z = Math.sin(theta) * s * capR;
				y = capY + capT * (0.15 + 0.75 * Math.sqrt(Math.max(0.0, 1.0 - s * s / 0.49)) * (0.6 + 0.4 * p.w));
				float topLight = 1.08F;
				r = baseGrey * topLight * 1.08F; g = baseGrey * topLight; b = baseGrey * topLight * 0.92F;
				size = (float) ((16 + 10 * p.sizeFactor) * (0.45 + 0.55 * rise));
				alpha = 0.85F;
			}
			case STEM -> {
				double top = Math.max(10.0, capY - capT * 0.55);
				double f = p.v;
				double h = f * top;
				double flare = Math.max(0.0, (f - 0.78) / 0.22);
				double radius = (14 + 12 * (1 - f) * (1 - f) + 34 * flare * flare) * (0.45 + 0.55 * rise);
				double s = Math.sqrt(p.w) * radius;
				double spin = theta + a * 0.0015;
				x = Math.cos(spin) * s;
				z = Math.sin(spin) * s;
				y = h;
				float light = 0.78F + 0.25F * (float) f;
				r = baseGrey * light * 1.06F; g = baseGrey * light; b = baseGrey * light * 0.94F;
				size = (float) ((8 + 6 * p.sizeFactor) * (0.5 + 0.5 * rise));
				// The stem builds upward behind the rising fireball.
				alpha = (float) (0.85 * Mth.clamp((a - 10 - f * 120) / 40.0, 0.0, 1.0));
			}
			case SKIRT -> {
				double reach = 35 + 125 * (1.0 - Math.exp(-a / 110.0));
				double s = (0.55 + 0.45 * Math.sqrt(p.v)) * reach;
				x = Math.cos(theta) * s;
				z = Math.sin(theta) * s;
				y = 2 + 16 * p.w * (1.0 - 0.4 * s / reach);
				float light = 0.95F;
				r = baseGrey * light * 1.1F; g = baseGrey * light * 1.02F; b = baseGrey * light * 0.9F;
				size = (float) (9 + 7 * p.sizeFactor);
				alpha = (float) (0.6 * Mth.clamp(1.0 - (a - 900) / 600.0, 0.0, 1.0));
			}
			default -> { // EMBER: the fireball inside the cap, glowing then cooling away
				double major = capR * 0.55;
				double phi = p.v * Mth.TWO_PI - a * 0.0045;
				double fill = Math.sqrt(p.w) * 0.8;
				double radial = major + Math.cos(phi) * capR * 0.3 * fill;
				x = Math.cos(theta) * radial;
				z = Math.sin(theta) * radial;
				y = capY + Math.sin(phi) * capT * 0.6 * fill;
				float hot = (float) Mth.clamp(1.0 - (a - 40) / 320.0, 0.0, 1.0);
				r = 1.0F; g = 0.35F + 0.45F * hot * hot; b = 0.08F + 0.2F * hot * hot * hot;
				size = (float) ((14 + 10 * p.sizeFactor) * (0.5 + 0.5 * rise));
				alpha = 0.8F * hot;
			}
		}
		if (p.role != Role.EMBER) {
			// Lit from inside while hot.
			r = Mth.lerp(heat * 0.7F, r, 0.62F);
			g = Mth.lerp(heat * 0.7F, g, 0.24F);
			b = Mth.lerp(heat * 0.7F, b, 0.10F);
			// Fade in quickly; after 90 s thin out one puff at a time, each fully gone by 117 s,
			// and the whole cloud by 120 s (no pop when the puffs are removed).
			alpha *= (float) Mth.clamp(a / 25.0, 0.0, 1.0);
			double fadeEnd = CloudTimeline.LIFETIME - 60.0;
			double fadeStart = CloudTimeline.FADE_START + p.phase * 300.0;
			if (a > fadeStart) alpha *= (float) (1.0 - CloudTimeline.smooth((a - fadeStart) / (fadeEnd - fadeStart)));
			alpha *= (float) Mth.clamp((CloudTimeline.LIFETIME - a) / 120.0, 0.0, 1.0);
			// Slow dispersal: puffs drift and swell as it fades.
			double spread = Math.max(0.0, a - CloudTimeline.FADE_START) / (CloudTimeline.LIFETIME - CloudTimeline.FADE_START);
			size *= (float) (1.0 + 0.5 * spread);
			x *= 1.0 + 0.15 * spread;
			z *= 1.0 + 0.15 * spread;
		}
		double wobble = Math.sin(a * 0.01 + p.phase * 40.0) * 2.0;
		p.moveTo(base.x + x + wobble, base.y + y, base.z + z + wobble * 0.7);
		p.look(r, g, b, alpha, size);
	}
}
