package net.season6.dragons.client;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.Dragons;
import net.season6.dragons.arena.PlayerState;
import net.season6.dragons.net.BoltPayload;
import net.season6.dragons.net.OrbPayload;

/**
 * Mythrax's balls of lightning in flight, flown by each client on the same drifting path as the server
 * ({@link OrbPayload#at}): drawn by his renderer as a crackling ball of light, with little arcs jumping off it and
 * sparks trailing. Gone where the server's bursts: on a block or a standing player in its path, or when its time is up.
 */
public final class Orbs {
	private static final class Orb {
		final OrbPayload path;
		int age;

		Orb(OrbPayload path) {
			this.path = path;
		}
	}

	private static final List<Orb> ORBS = new ArrayList<>();

	private Orbs() {}

	public static boolean active() {
		return !ORBS.isEmpty();
	}

	public static void add(OrbPayload p) {
		ORBS.add(new Orb(p));
	}

	/** Where the orbs are this frame (x, y, z each) and how many. */
	public static int positions(float partial, float[][] out) {
		int n = ORBS.size();
		if (out[0].length < n * 3) out[0] = new float[n * 3];
		for (int i = 0; i < n; i++) {
			Orb o = ORBS.get(i);
			double[] p = o.path.at(o.age + partial);
			out[0][i * 3] = (float) p[0];
			out[0][i * 3 + 1] = (float) p[1];
			out[0][i * 3 + 2] = (float) p[2];
		}
		return n;
	}

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) {
			ORBS.clear();
			return;
		}
		if (mc.isPaused()) return;
		RandomSource r = level.getRandom();
		for (Iterator<Orb> it = ORBS.iterator(); it.hasNext(); ) {
			Orb o = it.next();
			double[] p0 = o.path.at(o.age), p1 = o.path.at(o.age + 1);
			Vec3 from = new Vec3(p0[0], p0[1], p0[2]), to = new Vec3(p1[0], p1[1], p1[2]);
			if (++o.age > o.path.life() || hits(mc, level, from, to)) {
				it.remove();
				continue;
			}
			// arcs jumping off it, sparks trailing behind
			int arcs = 1 + r.nextInt(2);
			for (int i = 0; i < arcs; i++) {
				Vec3 d = new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).normalize().scale(0.9 + r.nextDouble() * 0.8);
				Bolts.spawn(to, to.add(d), 0.035F, 2, BoltPayload.ARC, r.nextLong());
			}
			Vec3 back = from.subtract(to.subtract(from).scale(0.5));
			level.addParticle(Dragons.SPARK, true, true, back.x, back.y, back.z, r.nextGaussian() * 0.06, r.nextGaussian() * 0.06, r.nextGaussian() * 0.06);
			if (o.age % 3 == 0) level.addParticle(Dragons.ARC_GLOW, true, true, to.x, to.y, to.z, 0, 0, 0);
		}
	}

	/** Same test as the server: a block in the way, or a standing player within half a block of the path. */
	private static boolean hits(Minecraft mc, ClientLevel level, Vec3 from, Vec3 to) {
		if (mc.player != null && level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player)).getType() != HitResult.Type.MISS)
			return true;
		for (AbstractClientPlayer p : level.players()) {
			if (p.isSpectator() || p.isCreative() || !p.isAlive() || PlayerState.isDowned(p)) continue;
			if (p.getBoundingBox().inflate(0.5).clip(from, to).isPresent()) return true;
		}
		return false;
	}
}
