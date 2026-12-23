package net.season6.dragons.client;

import java.util.HashMap;
import java.util.Map;

import org.joml.Vector3fc;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.Dragons;
import net.season6.dragons.boss.Glacius;

/**
 * Glacius on each client (1.7.0): the hiss of her frost breath, a loop that follows her mouth while she breathes; and
 * the long winter, timed from her synced action: from her shriek a blizzard whirls round her, thicker and louder as
 * the cocoon closes (driven snow round the camera, mist swirling round her, the wind's howl); in the stillness the
 * wind cuts out and the snow hangs in the air; the shattering flashes the screen, shakes the camera and sends a shock
 * wave out that flings the hanging snow away ({@link FrostParticles.StormFlake}); the crash shakes it again.
 */
public final class WinterFx {
	/** Storm modes for the flakes. */
	static final int BLOW = 0, STILL = 1, BURST = 2;
	/** How fast the shattering's shock wave runs outward (blocks a tick). */
	static final double WAVE_SPEED = 3.5;
	static int mode = BLOW;
	static double eyeX, eyeZ, burstX, burstY, burstZ;
	private static long burstTick;
	private static int stormOwner = -1, lastT = -1;
	private static double windLevel = -1.0;
	private static LoopSound wind;
	private static final Map<Integer, LoopSound> HISS = new HashMap<>();

	private WinterFx() {}

	/** How far the shock wave has run. */
	static double burstRadius() {
		ClientLevel level = Minecraft.getInstance().level;
		return level == null ? 1.0E9 : (level.getGameTime() - burstTick + 1) * WAVE_SPEED;
	}

	public static void tick(Glacius g) {
		Minecraft mc = Minecraft.getInstance();
		if (!(g.level() instanceof ClientLevel level) || mc.player == null) return;
		hiss(mc, g);
		int t = g.clientAction == Glacius.PHASE ? g.actionTicks() : -1;
		if (t < 0) {
			if (stormOwner == g.getId()) endStorm();
			return;
		}
		stormOwner = g.getId();
		double dist = mc.player.distanceTo(g);
		RandomSource r = level.getRandom();
		eyeX = g.getX();
		eyeZ = g.getZ();
		if (t >= Glacius.SHRIEK && t < Glacius.STILL) {
			mode = BLOW;
			float k = Mth.clamp((t - Glacius.SHRIEK) / (float) (Glacius.SEALED - Glacius.SHRIEK), 0.0F, 1.0F);
			if (dist < 100.0) {
				storm(mc, level, g, r, k);
				windLevel = 0.3 + 0.9 * k;
				if (wind == null || wind.ending()) {
					wind = new LoopSound(Dragons.GLACIUS_BLIZZARD, null, () -> windLevel, 0.03F, 0.35F);
					mc.getSoundManager().play(wind);
				}
			} else windLevel = -1.0;
			if (lastT < Glacius.SHRIEK && dist < 90) CameraShake.shake(0.4F * fade(dist, 90));
		} else if (t >= Glacius.STILL && t < Glacius.SHATTER) {
			// the stillness: the wind cuts out, the snow hangs where it is
			mode = STILL;
			windLevel = -1.0;
		} else if (t >= Glacius.SHATTER) {
			windLevel = -1.0;
			if (lastT < Glacius.SHATTER) {
				mode = BURST;
				burstTick = level.getGameTime();
				burstX = g.getX();
				burstY = g.getY() + 2.2;
				burstZ = g.getZ();
				if (dist < 140) {
					CameraShake.shake(1.2F * fade(dist, 140));
					CameraShake.flash(0.85F * fade(dist, 140), 0xCFF4FF);
				}
			}
			if (t >= Glacius.SHATTER + 40) mode = BLOW;
			if (lastT < Glacius.CRASH && t >= Glacius.CRASH && dist < 80) CameraShake.shake(0.9F * fade(dist, 80));
		}
		lastT = t;
	}

	private static void endStorm() {
		mode = BLOW;
		windLevel = -1.0;
		stormOwner = -1;
		lastT = -1;
	}

	/** Driven snow round the camera, a whiteout of mist low over the floor, a vortex of snow and glints whirling round her. */
	private static void storm(Minecraft mc, ClientLevel level, Glacius g, RandomSource r, float k) {
		ParticleStatus ps = mc.options.particles().get();
		float amount = ps == ParticleStatus.ALL ? 1.0F : ps == ParticleStatus.DECREASED ? 0.5F : 0.2F;
		Vec3 cam = mc.gameRenderer.mainCamera().position();
		int n = (int) ((10 + 46 * k) * amount);
		for (int i = 0; i < n; i++)
			level.addParticle(Dragons.STORM_FLAKE, cam.x + (r.nextDouble() - 0.5) * 40, cam.y - 4 + r.nextDouble() * 18, cam.z + (r.nextDouble() - 0.5) * 40, 0, 0, 0);
		// the whiteout: cold mist drifting low over the floor (against the night sky mist would read as smoke)
		if (r.nextFloat() < 0.7F * k * amount) {
			double a = r.nextDouble() * Mth.TWO_PI, d = 4 + r.nextDouble() * 12;
			double x = cam.x + Math.cos(a) * d, z = cam.z + Math.sin(a) * d;
			double ex = x - eyeX, ez = z - eyeZ, ed = Math.max(1.0, Math.sqrt(ex * ex + ez * ez));
			double floor = g.getY() - 11.0; // she hangs 11 over the floor
			level.addParticle(Dragons.FROST_MIST, x, Math.max(floor, cam.y - 3) + r.nextDouble() * 1.5, z, -ez / ed * 0.35, -0.01, ex / ed * 0.35);
		}
		// a vortex of driven snow and glints whirling round her as the ice closes in
		for (int i = 0, m = (int) ((6 + 22 * k) * amount); i < m; i++) {
			double a = r.nextDouble() * Mth.TWO_PI, d = 5 + r.nextDouble() * 9;
			double x = g.getX() + Math.cos(a) * d, z = g.getZ() + Math.sin(a) * d;
			level.addParticle(Dragons.STORM_FLAKE, x, g.getY() - 3 + r.nextDouble() * 11, z, 0, 0, 0);
		}
		if (r.nextFloat() < 0.3F + 0.6F * k) {
			double a = r.nextDouble() * Mth.TWO_PI, d = 6 + r.nextDouble() * 6;
			level.addParticle(Dragons.FROST_GLINT, g.getX() + Math.cos(a) * d, g.getY() + r.nextDouble() * 6, g.getZ() + Math.sin(a) * d, -Math.sin(a) * 0.4, 0.0, Math.cos(a) * 0.4);
		}
	}

	/** The hiss of the frost breath: one loop per breathing dragon, at her mouth, gone when the breath stops. */
	private static void hiss(Minecraft mc, Glacius g) {
		HISS.values().removeIf(LoopSound::isStopped);
		if (g.breathState().x() <= 0.0F) return;
		LoopSound cur = HISS.get(g.getId());
		if (cur != null && !cur.ending()) return;
		LoopSound s = new LoopSound(Dragons.GLACIUS_HISS, () -> {
			if (g.isRemoved() || g.isDeadOrDying()) return null;
			Vector3fc b = g.breathState();
			return b.x() <= 0.0F ? null : g.at(b.x(), b.y(), 0);
		}, () -> 1.0, 0.25F, 0.2F);
		HISS.put(g.getId(), s);
		mc.getSoundManager().play(s);
	}

	/** 1 up close, down to 0.3 at {@code range}. */
	private static float fade(double dist, double range) {
		return (float) Mth.clamp(1.0 - 0.7 * dist / range, 0.3, 1.0);
	}
}
