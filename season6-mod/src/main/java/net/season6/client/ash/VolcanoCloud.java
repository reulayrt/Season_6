package net.season6.client.ash;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.season6.Season6;
import net.season6.ash.AshCloudTimeline;
import net.season6.ash.VolcanoCloudPayload;

/**
 * A volcanic ash cloud, built the same way as the explosives mod's Bomb mushroom cloud: a few
 * thousand big smoke puffs placed every tick on a procedural shape (AshCloudTimeline):
 *
 *   COLUMN   eruption column; puffs keep rising through it, glowing orange near the vent
 *   CANOPY   wide flat ash cloud fed by the column, spreading out to ~380 blocks
 *   CURTAIN  ash streaming down out of the canopy (what it looks like from outside)
 *   VENT     ash rolling along the ground around the vent
 *   EMBER    glowing core at the vent while erupting
 *
 * While it stands, the ground under the canopy is dark (darknessAt → AshSky / SkyRendererMixin) and
 * ash snows down around the player (ashfall). It lasts until the server says it ends (next morning).
 */
public final class VolcanoCloud {
	enum Role { COLUMN, CANOPY, CURTAIN, VENT, EMBER }

	private static final List<VolcanoCloud> CLOUDS = new ArrayList<>();

	private final ClientLevel level;
	private final Vec3 vent;
	private final long seed;
	private int age;
	private int eruptionEnd;
	private int end;
	private boolean gone;

	private VolcanoCloud(ClientLevel level, VolcanoCloudPayload p) {
		this.level = level;
		this.vent = p.vent();
		this.seed = p.seed();
		this.age = p.age();
		this.eruptionEnd = p.eruptionEnd();
		this.end = p.end();
	}

	public static void onPayload(VolcanoCloudPayload payload) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) return;
		for (VolcanoCloud cloud : CLOUDS) {
			if (cloud.seed == payload.seed() && cloud.level == level) {
				cloud.age = payload.age();
				cloud.eruptionEnd = payload.eruptionEnd();
				cloud.end = payload.end();
				return;
			}
		}
		if (!AshCloudTimeline.alive(payload.age(), payload.end())) return;
		VolcanoCloud cloud = new VolcanoCloud(level, payload);
		CLOUDS.add(cloud);
		cloud.spawnPuffs();
	}

	public static void tickAll(Minecraft minecraft) {
		if (CLOUDS.isEmpty()) return;
		ClientLevel level = minecraft.level;
		CLOUDS.removeIf(c -> {
			if (c.level != level || !AshCloudTimeline.alive(++c.age, c.end)) {
				c.gone = true;
				return true;
			}
			return false;
		});
		ashfall(minecraft);
	}

	/** How dark the sky is at this spot because of ash clouds (0..1). */
	public static float darknessAt(Vec3 pos) {
		float d = 0.0F;
		for (VolcanoCloud c : CLOUDS) {
			double dx = pos.x - c.vent.x, dz = pos.z - c.vent.z;
			d = Math.max(d, AshCloudTimeline.darknessAt(c.age, c.end, Math.sqrt(dx * dx + dz * dz)));
		}
		return d;
	}

	public static void clear() {
		CLOUDS.forEach(c -> c.gone = true);
		CLOUDS.clear();
	}

	boolean isGone() {
		return gone;
	}

	// ------------------------------------------------------------------ ash snowing on the player

	/**
	 * Heavy ash snowfall around the camera while under a canopy; not under a roof. Flakes are our own
	 * particle (AshFlakeParticle) in our own group, so the eruption's particle flood can't crowd them
	 * out; a little vanilla white_ash adds fine dust.
	 */
	private static void ashfall(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.isPaused()) return;
		Vec3 cam = minecraft.gameRenderer.mainCamera().position();
		float dark = darknessAt(cam);
		if (dark < 0.05F) return;
		var engine = minecraft.particleEngine;
		RandomSource rng = level.getRandom();
		int flakes = (int) (dark * 75 * quality());
		for (int i = 0; i < flakes; i++) {
			double x = cam.x + (rng.nextDouble() * 2 - 1) * 32;
			double z = cam.z + (rng.nextDouble() * 2 - 1) * 32;
			double y = cam.y - 6 + rng.nextDouble() * 32;
			if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z)) > y) continue;
			engine.createParticle(Season6.ASH_FLAKE, x, y, z, 0, 0, 0);
		}
		int dust = (int) (dark * 20 * quality());
		for (int i = 0; i < dust; i++) {
			double x = cam.x + (rng.nextDouble() * 2 - 1) * 16;
			double z = cam.z + (rng.nextDouble() * 2 - 1) * 16;
			double y = cam.y - 3 + rng.nextDouble() * 14;
			if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z)) > y) continue;
			level.addParticle(ParticleTypes.WHITE_ASH, x, y, z, 0, 0, 0);
		}
	}

	private static float quality() {
		ParticleStatus status = Minecraft.getInstance().options.particles().get();
		return status == ParticleStatus.ALL ? 1.0F : status == ParticleStatus.DECREASED ? 0.7F : 0.45F;
	}

	// ------------------------------------------------------------------ spawning

	private void spawnPuffs() {
		float q = quality();
		RandomSource rng = RandomSource.create(seed);
		spawn(Role.COLUMN, (int) (650 * q), rng);
		spawn(Role.CANOPY, (int) (1500 * q), rng);
		spawn(Role.CURTAIN, (int) (450 * q), rng);
		spawn(Role.VENT, (int) (220 * q), rng);
		if (eruptionEnd < 0) spawn(Role.EMBER, (int) (200 * q), rng);
	}

	private void spawn(Role role, int count, RandomSource rng) {
		var engine = Minecraft.getInstance().particleEngine;
		for (int i = 0; i < count; i++) {
			Particle p = engine.createParticle(Season6.ASH_PUFF, vent.x, vent.y, vent.z, 0, 0, 0);
			if (!(p instanceof AshPuffParticle puff)) return;
			puff.cloud = this;
			puff.role = role;
			puff.u = rng.nextFloat();
			puff.v = rng.nextFloat();
			puff.w = rng.nextFloat();
			puff.phase = rng.nextFloat();
			puff.sizeFactor = 0.75F + rng.nextFloat() * 0.5F;
			puff.shade = 0.85F + rng.nextFloat() * 0.3F;
			puff.setLifetime(Integer.MAX_VALUE / 4);
			place(puff);
			puff.snap();
		}
	}

	// ------------------------------------------------------------------ shape

	/** Put a puff where it belongs on the cloud right now and set its colour, alpha and size. */
	void place(AshPuffParticle p) {
		double a = age;
		double rise = AshCloudTimeline.rise(a);
		double top = AshCloudTimeline.columnTop(a);
		double capY = AshCloudTimeline.canopyHeight(a);
		double capT = AshCloudTimeline.canopyThickness(a);
		double capR = AshCloudTimeline.canopyRadius(a);
		double column = AshCloudTimeline.columnStrength(a, eruptionEnd);
		double canopy = AshCloudTimeline.canopyStrength(a, end);
		double theta = p.u * Mth.TWO_PI + a * 0.0004 * (p.phase - 0.3);
		float grey = 0.34F * p.shade;
		double x, y, z;
		float r, g, b, alpha, size;
		switch (p.role) {
			case COLUMN -> {
				// Puffs keep climbing the column (one trip ~45 s) and widen as they rise.
				double f = frac(p.v + a * 0.0011);
				double radius = (7 + 22 * f + 10 * f * f) * (0.5 + 0.5 * rise);
				double s = Math.sqrt(p.w) * radius;
				double spin = theta + a * 0.002;
				x = Math.cos(spin) * s;
				z = Math.sin(spin) * s;
				y = f * top;
				float light = (float) (0.75 + 0.3 * f);
				r = grey * light * 1.08F; g = grey * light; b = grey * light * 0.9F;
				// Lit orange from below near the vent while erupting.
				float heat = (float) (Mth.clamp(1.0 - f / 0.25, 0.0, 1.0) * column);
				r = Mth.lerp(heat * 0.75F, r, 0.78F);
				g = Mth.lerp(heat * 0.75F, g, 0.30F);
				b = Mth.lerp(heat * 0.75F, b, 0.10F);
				size = (float) ((7 + 9 * f + 4 * p.sizeFactor) * (0.5 + 0.5 * rise));
				alpha = (float) (0.85 * column * AshCloudTimeline.smooth(f / 0.06) * AshCloudTimeline.smooth((1 - f) / 0.12));
			}
			case CANOPY -> {
				// Wide flat cloud, thicker in the middle; spreads as capR grows.
				double s = Math.sqrt(p.v);
				x = Math.cos(theta) * s * capR;
				z = Math.sin(theta) * s * capR;
				double thick = capT * (1.0 - 0.55 * s * s);
				y = capY + (p.w - 0.5) * thick + (1.0 - s) * capT * 0.35;
				float light = 0.85F + 0.25F * p.w;
				r = grey * light * 1.06F; g = grey * light; b = grey * light * 0.92F;
				size = (float) Mth.clamp((14 + 10 * p.sizeFactor) * capR / 180.0, 10.0, 46.0);
				alpha = (float) (0.82 * (1.0 - AshCloudTimeline.smooth((s - 0.85) / 0.15)) * fadeOut(p, a));
			}
			case CURTAIN -> {
				// Ash streaming down out of the canopy (one fall ~20 s).
				double s = Math.sqrt(p.v) * 0.9;
				double drop = frac(p.w + a * 0.0025);
				x = Math.cos(theta) * s * capR;
				z = Math.sin(theta) * s * capR;
				y = capY - capT * 0.5 - drop * 70.0;
				r = grey * 1.15F; g = grey * 1.1F; b = grey * 1.02F;
				size = (float) (10 + 6 * p.sizeFactor);
				alpha = (float) (0.28 * (1.0 - drop) * AshCloudTimeline.smooth(drop / 0.1)
						* AshCloudTimeline.darkness(a, end) * fadeOut(p, a));
			}
			case VENT -> {
				// Ash rolling along the ground around the vent while erupting.
				double reach = 20 + 50 * (1.0 - Math.exp(-a / 300.0));
				double s = (0.4 + 0.6 * Math.sqrt(p.v)) * reach;
				x = Math.cos(theta) * s;
				z = Math.sin(theta) * s;
				y = 1 + 10 * p.w;
				r = grey * 1.1F; g = grey * 1.04F; b = grey * 0.94F;
				size = 8 + 6 * p.sizeFactor;
				alpha = (float) (0.55 * column);
			}
			default -> { // EMBER: glowing core above the vent
				double f = frac(p.v + a * 0.002);
				double radius = (4 + 6 * f) * Math.sqrt(p.w);
				x = Math.cos(theta) * radius;
				z = Math.sin(theta) * radius;
				y = f * Math.min(top, 60.0);
				float hot = (float) (1.0 - f);
				r = 1.0F; g = 0.30F + 0.45F * hot * hot; b = 0.06F + 0.2F * hot * hot * hot;
				size = 6 + 6 * p.sizeFactor;
				alpha = (float) (0.75 * hot * column);
			}
		}
		// Fade in quickly when the cloud appears.
		alpha *= (float) Mth.clamp(a / 25.0, 0.0, 1.0) * (float) Math.min(1.0, canopy * 1.5);
		double wobble = Math.sin(a * 0.01 + p.phase * 40.0) * 2.0;
		p.moveTo(vent.x + x + wobble, vent.y + y, vent.z + z + wobble * 0.7);
		p.look(r, g, b, alpha, size);
	}

	/** At the end (morning) the canopy thins out one puff at a time, then is gone. */
	private double fadeOut(AshPuffParticle p, double a) {
		if (end < 0 || a <= end) return 1.0;
		double fadeStart = end + p.phase * AshCloudTimeline.FADE_TICKS * 0.5;
		return 1.0 - AshCloudTimeline.smooth((a - fadeStart) / (AshCloudTimeline.FADE_TICKS * 0.5));
	}

	private static double frac(double v) {
		return v - Math.floor(v);
	}
}
