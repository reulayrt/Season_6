package net.season6.dragons.client;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.season6.dragons.Dragons;
import net.season6.dragons.net.FireRingPayload;

/** Draws Vorgrath's spreading rings of fire: a solid wall of flame racing outward, sparks above it. */
public final class FireRings {
	private record Ring(double x, double y, double z, float speed, float max, long start) {}

	private static final List<Ring> RINGS = new ArrayList<>();
	/** Flames per tick per ring at most (a 30-block ring is ~190 blocks round). */
	private static final int MAX_POINTS = 240;

	private FireRings() {}

	public static void add(FireRingPayload p) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) return;
		RINGS.add(new Ring(p.x(), p.y(), p.z(), p.speed(), p.max(), level.getGameTime()));
	}

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null || mc.isPaused()) {
			if (level == null) RINGS.clear();
			return;
		}
		RandomSource random = level.getRandom();
		long now = level.getGameTime();
		for (Iterator<Ring> it = RINGS.iterator(); it.hasNext(); ) {
			Ring ring = it.next();
			double r = (now - ring.start) * ring.speed;
			if (r > ring.max || now < ring.start) {
				it.remove();
				continue;
			}
			int n = Math.min(MAX_POINTS, Math.max(12, (int) (r * Mth.TWO_PI / 0.8)));
			double off = random.nextDouble() * Mth.TWO_PI;
			for (int i = 0; i < n; i++) {
				double a = off + i * Mth.TWO_PI / n, ca = Math.cos(a), sa = Math.sin(a);
				double rr = r + (random.nextDouble() - 0.5) * 0.6;
				double x = ring.x + ca * rr, z = ring.z + sa * rr;
				level.addParticle(Dragons.FIRE_WALL, true, true, x, ring.y + 0.05, z, ca * ring.speed * 0.6, 0.02, sa * ring.speed * 0.6);
				if (i % 3 == 0) level.addParticle(Dragons.FLAME, true, true, x - ca * 0.3, ring.y + 0.05, z - sa * 0.3, ca * ring.speed * 0.5, 0.03, sa * ring.speed * 0.5);
				if (random.nextInt(6) == 0) level.addParticle(Dragons.EMBER, true, true, x, ring.y + 0.8, z, ca * 0.05, 0.12, sa * 0.05);
			}
		}
	}
}
