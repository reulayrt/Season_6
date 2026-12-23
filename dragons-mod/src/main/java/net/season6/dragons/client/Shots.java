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
import net.season6.dragons.net.ShotPayload;

/**
 * Vorgrath's fireballs in flight, flown by each client from one {@link ShotPayload}: a head particle that moves itself
 * along the arc (smooth between ticks, never missing a frame) plus a trail of flame, sparks and smoke spawned here
 * every tick. Ends the head where the server's fireball bursts: on a block or a standing player in its path.
 */
public final class Shots {
	private static final class Shot {
		Vec3 pos, vel;
		final double gravity;
		final boolean big;
		final int life;
		int age;
		final FireParticles.Fireball head;

		Shot(ShotPayload p, FireParticles.Fireball head) {
			this.pos = new Vec3(p.x(), p.y(), p.z());
			this.vel = new Vec3(p.vx(), p.vy(), p.vz());
			this.gravity = p.gravity();
			this.big = p.big();
			this.life = p.life();
			this.head = head;
		}
	}

	private static final List<Shot> SHOTS = new ArrayList<>();

	private Shots() {}

	public static void add(ShotPayload p) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null) return;
		FireParticles.Fireball head = FireParticles.flyingFireball(level, p.x(), p.y(), p.z(), p.vx(), p.vy(), p.vz(), p.gravity(), p.life() + 1, p.big());
		if (head != null) mc.particleEngine.add(head);
		SHOTS.add(new Shot(p, head));
	}

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) {
			SHOTS.clear();
			return;
		}
		if (mc.isPaused()) return;
		RandomSource random = level.getRandom();
		for (Iterator<Shot> it = SHOTS.iterator(); it.hasNext(); ) {
			Shot s = it.next();
			s.vel = s.vel.add(0, -s.gravity, 0);
			Vec3 next = s.pos.add(s.vel);
			if (++s.age > s.life || hits(mc, level, s.pos, next)) {
				if (s.head != null) s.head.remove();
				it.remove();
				continue;
			}
			s.pos = next;
			// the trail: flame licking off behind, sparks, a wisp of smoke
			Vec3 back = s.pos.subtract(s.vel.scale(0.5));
			level.addParticle(Dragons.FIREBALL, true, true, back.x, back.y, back.z, 0, 0, 0);
			int blasts = s.big ? 2 : 1;
			for (int i = 0; i < blasts; i++) {
				Vec3 b = s.pos.subtract(s.vel.scale(0.6 + random.nextDouble() * 0.4));
				level.addParticle(Dragons.FIRE_BLAST, true, true, b.x + random.nextGaussian() * 0.12, b.y + random.nextGaussian() * 0.12, b.z + random.nextGaussian() * 0.12,
						s.vel.x * 0.1 + random.nextGaussian() * 0.02, s.vel.y * 0.1 + random.nextGaussian() * 0.02, s.vel.z * 0.1 + random.nextGaussian() * 0.02);
			}
			for (int i = 0; i < 2; i++)
				level.addParticle(Dragons.EMBER, true, true, s.pos.x + random.nextGaussian() * 0.2, s.pos.y + random.nextGaussian() * 0.2, s.pos.z + random.nextGaussian() * 0.2,
						random.nextGaussian() * 0.03, random.nextGaussian() * 0.03, random.nextGaussian() * 0.03);
			if (s.age % 2 == 0)
				level.addParticle(Dragons.CINDER, true, true, back.x, back.y, back.z, -s.vel.x * 0.05, 0.03 - s.vel.y * 0.05, -s.vel.z * 0.05);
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
