package net.season6.dragons.client;

import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.Dragons;
import net.season6.dragons.boss.Vorgrath;
import net.season6.dragons.net.ChannelPayload;

/**
 * Vorgrath's phase change on each client, timed from her synced action: while she channels, wisps of fire stream from
 * the pillar crowns and the moat ({@link ChannelPayload}) and embers rise off the floor, all spiralling into the orb at
 * her chest (the orb and the flame tendrils along the same paths are drawn by {@link DragonRenderer}); the ground
 * trembles more and more; the hush is still; the burst flashes the screen, and it and the crash shake the camera hard.
 */
public final class PhaseFx {
	private PhaseFx() {}

	public static void receive(ChannelPayload p) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) return;
		Entity e = level.getEntity(p.entity());
		if (e instanceof Vorgrath v) {
			v.channelFrom = p.sources();
			v.channelFloor = p.floorY();
		}
	}

	public static void tick(Vorgrath v) {
		Minecraft mc = Minecraft.getInstance();
		if (!(v.level() instanceof ClientLevel level) || mc.player == null) return;
		int t = v.actionTicks();
		double dist = mc.player.distanceTo(v);
		RandomSource r = level.getRandom();
		if (t >= Vorgrath.CHANNEL_START && t < Vorgrath.CHANNEL_END) {
			float k = (t - Vorgrath.CHANNEL_START) / (float) (Vorgrath.CHANNEL_END - Vorgrath.CHANNEL_START);
			Supplier<Vec3> orb = () -> v.isRemoved() || v.clientAction != Vorgrath.PHASE || v.actionTicks() >= Vorgrath.CHANNEL_END + 6 ? null
					: v.body(Vorgrath.ORB_FWD, Vorgrath.ORB_UP, 0);
			// streams of fire from the pillar crowns and the moat
			for (Vec3 from : v.channelFrom) {
				if (r.nextFloat() > 0.1F + 0.16F * k) continue;
				wisp(mc, level, from.add((r.nextDouble() - 0.5) * 1.2, r.nextDouble() * 0.8, (r.nextDouble() - 0.5) * 1.2), orb, 0.5F + 0.35F * k, 0.35);
			}
			// embers drawn up off the whole floor
			double floor = Double.isNaN(v.channelFloor) ? v.getY() - 12 : v.channelFloor;
			for (int i = 0, n = (r.nextFloat() < 0.5F ? 1 : 0) + (int) (2.5F * k); i < n; i++) {
				double a = r.nextDouble() * Mth.TWO_PI, d = 8 + r.nextDouble() * 28;
				wisp(mc, level, new Vec3(v.getX() + Math.cos(a) * d, floor + 0.3, v.getZ() + Math.sin(a) * d), orb, 0.22F + 0.1F * k, 0.7);
			}
			// flames licking round the orb
			Vec3 o = v.body(Vorgrath.ORB_FWD, Vorgrath.ORB_UP, 0);
			float rad = Vorgrath.orbRadius(t);
			if (t % 2 == 0) level.addParticle(Dragons.FIRE_BLAST, o.x + (r.nextDouble() - 0.5) * rad, o.y + (r.nextDouble() - 0.5) * rad, o.z + (r.nextDouble() - 0.5) * rad,
					(r.nextDouble() - 0.5) * 0.05, 0.04, (r.nextDouble() - 0.5) * 0.05);
			// the ground trembles, more and more
			if (dist < 90) CameraShake.shake((0.1F + 0.35F * k * k) * fade(dist, 90));
		} else if (t >= Vorgrath.CHANNEL_END && t < Vorgrath.BURST) {
			// the hush: embers pulled hard into the wrapped-up orb
			Vec3 o = v.body(Vorgrath.ORB_FWD, Vorgrath.ORB_UP, 0);
			for (int i = 0; i < 3; i++) {
				Vec3 d = new Vec3(r.nextGaussian(), r.nextGaussian() * 0.6, r.nextGaussian()).normalize().scale(4 + r.nextDouble() * 3);
				level.addParticle(Dragons.EMBER, o.x + d.x, o.y + d.y, o.z + d.z, -d.x * 0.12, -d.y * 0.12, -d.z * 0.12);
			}
		} else if (t == Vorgrath.BURST) {
			if (dist < 140) {
				CameraShake.shake(1.3F * fade(dist, 140));
				CameraShake.flash(0.8F * fade(dist, 140), 0xFFD9A0);
			}
		} else if (t == Vorgrath.CRASH) {
			if (dist < 80) CameraShake.shake(0.9F * fade(dist, 80));
		}
	}

	/** 1 up close, down to 0.3 at {@code range}. */
	private static float fade(double dist, double range) {
		return (float) Mth.clamp(1.0 - 0.7 * dist / range, 0.3, 1.0);
	}

	private static void wisp(Minecraft mc, ClientLevel level, Vec3 at, Supplier<Vec3> target, float size, double swirl) {
		FireParticles.Wisp w = FireParticles.wisp(level, at.x, at.y, at.z, target, size, swirl);
		if (w != null) mc.particleEngine.add(w);
	}
}
