package net.season6.dragons.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.joml.Vector3fc;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.DragonKind;
import net.season6.dragons.Dragons;
import net.season6.dragons.arena.StormArena;
import net.season6.dragons.boss.Mythrax;
import net.season6.dragons.net.BoltPayload;
import net.season6.dragons.pet.DragonPet;
import net.season6.dragons.pet.PetKind;

/**
 * The storm round Mythrax, on each client. In his arena it rains hard ({@code mixin.client.LevelRainMixin} reports
 * {@link #rain} as the level's rain and thunder, so vanilla rain, its sound and shader packs follow): lighter while he
 * sleeps, full while he fights, silent in the hush of his phase change, clearing when he dies. Lightning plays out at
 * sea and on the sea stacks (drawn by {@link Bolts}), each with its thunder arriving late with distance and a flash of
 * the sky. Close strikes flash the sky too; the colossal ones flash the screen and shake the camera. The breath
 * crackles at his mouth while it lasts.
 */
public final class StormFx {
	/** Blocks of distance thunder travels a tick (about the speed of sound). */
	private static final double SOUND_SPEED = 17.0;
	private static float rain, rainPrev;
	private static int petOwner = -1;
	private static int owner = -1, nextAmbient = 40, lastFlash = -100, lastPhaseT = -1;
	private static final Map<Integer, LoopSound> CRACKLE = new HashMap<>();

	private record Thunder(Vec3 at, int when, float volume, float pitch) {}

	private static final List<Thunder> THUNDER = new ArrayList<>();
	private static int clock;

	private StormFx() {}

	/** The rain level in his arena for this frame (0 - 1). */
	public static float rain(float partial) {
		return Mth.lerp(partial, rainPrev, rain);
	}

	/** The Mythrax whose renderer draws the bolts and orbs (one, so they aren't drawn twice). */
	public static boolean owner(Mythrax m) {
		return m.getId() == owner;
	}

	/**
	 * With no Mythrax boss near, the young Mythrax nearest the player draws the bolts instead (its lightning bites,
	 * breath and strikes).
	 */
	public static boolean petOwner(DragonPet p) {
		return p.getId() == petOwner;
	}

	public static boolean inArena(ClientLevel level) {
		return level != null && level.dimension().equals(DragonKind.MYTHRAX.arena());
	}

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		rainPrev = rain;
		if (level == null || mc.player == null) {
			rain = rainPrev = 0.0F;
			owner = -1;
			petOwner = -1;
			THUNDER.clear();
			return;
		}
		if (mc.isPaused()) return;
		clock++;
		Mythrax m = null;
		double best = Double.MAX_VALUE;
		for (Mythrax e : level.getEntitiesOfClass(Mythrax.class, mc.player.getBoundingBox().inflate(256.0))) {
			double d = e.distanceToSqr(mc.player);
			if (d < best) {
				best = d;
				m = e;
			}
		}
		owner = m == null ? -1 : m.getId();
		petOwner = -1;
		if (m == null && Bolts.active()) {
			double near = Double.MAX_VALUE;
			for (DragonPet p : level.getEntitiesOfClass(DragonPet.class, mc.player.getBoundingBox().inflate(160.0), p -> p.kind == PetKind.MYTHRAX)) {
				double d = p.distanceToSqr(mc.player);
				if (d < near) {
					near = d;
					petOwner = p.getId();
				}
			}
		}
		boolean arena = inArena(level);
		float target;
		if (!arena) target = 0.0F;
		else if (m == null || m.isDeadOrDying()) target = 0.0F;
		else if (m.phase() == 0) target = 0.55F;
		else target = Mythrax.stormStrength(m.clientAction, m.actionTicks());
		if (!arena) rain = rainPrev = 0.0F;
		else rain += (target - rain) * (target < rain - 0.2F ? 0.25F : 0.04F);

		// thunder arriving late
		for (Iterator<Thunder> it = THUNDER.iterator(); it.hasNext(); ) {
			Thunder t = it.next();
			if (clock < t.when) continue;
			it.remove();
			level.playLocalSound(t.at.x, t.at.y, t.at.z, Dragons.MYTHRAX_THUNDER, SoundSource.WEATHER, t.volume, t.pitch, false);
		}
		if (arena && rain > 0.35F && --nextAmbient <= 0) {
			ambient(mc, level);
			nextAmbient = (int) ((25 + level.getRandom().nextInt(75)) / Math.max(0.4F, rain));
		}
	}

	/** Lightning out at sea, on a sea stack, or across the clouds. */
	private static void ambient(Minecraft mc, ClientLevel level) {
		RandomSource r = level.getRandom();
		double cx = Math.round(mc.player.getX() / 4096.0) * 4096.0 + 0.5, cz = 0.5;
		double floor = 96.0, sea = floor - StormArena.SEA_DROP;
		double roll = r.nextDouble();
		Vec3 a, b;
		if (roll < 0.2 && DragonKind.MYTHRAX.layout() instanceof StormArena arena && !arena.stacks().isEmpty()) {
			List<BlockPos> tops = arena.stackTops(new BlockPos((int) Math.floor(cx), (int) floor, 0));
			BlockPos t = tops.get(r.nextInt(tops.size()));
			b = Vec3.atCenterOf(t).add(0, 0.5, 0);
			a = b.add(r.nextGaussian() * 8, 55 + r.nextDouble() * 25, r.nextGaussian() * 8);
		} else if (roll < 0.35) {
			// across the clouds
			double ang = r.nextDouble() * Mth.TWO_PI, rr = 40 + r.nextDouble() * 90, y = floor + 55 + r.nextDouble() * 25;
			a = new Vec3(cx + Math.cos(ang) * rr, y, cz + Math.sin(ang) * rr);
			double ang2 = ang + (r.nextDouble() - 0.5) * 1.2;
			b = new Vec3(cx + Math.cos(ang2) * (rr + r.nextGaussian() * 20), y + r.nextGaussian() * 6, cz + Math.sin(ang2) * (rr + r.nextGaussian() * 20));
		} else {
			double ang = r.nextDouble() * Mth.TWO_PI, rr = 55 + r.nextDouble() * 85;
			b = new Vec3(cx + Math.cos(ang) * rr, sea, cz + Math.sin(ang) * rr);
			a = b.add(r.nextGaussian() * 10, 60 + r.nextDouble() * 30, r.nextGaussian() * 10);
		}
		boolean cloud = roll >= 0.2 && roll < 0.35;
		Bolts.spawn(a, b, cloud ? 0.3F : 0.38F + r.nextFloat() * 0.25F, 8 + r.nextInt(4), cloud ? BoltPayload.ARC : BoltPayload.STRIKE, r.nextLong());
		double dist = Math.sqrt(mc.player.distanceToSqr(b));
		if (dist < 170 && r.nextFloat() < 0.65F) flash(level, 2);
		thunder(b, dist, r);
	}

	private static void thunder(Vec3 at, double dist, RandomSource r) {
		float vol = (float) Mth.clamp(14.0 - dist * 0.04, 6.0, 14.0);
		THUNDER.add(new Thunder(at, clock + (int) (dist / SOUND_SPEED), vol, 0.75F + r.nextFloat() * 0.3F));
	}

	private static void flash(ClientLevel level, int ticks) {
		if (Minecraft.getInstance().options.hideLightningFlash().get()) return;
		level.setSkyFlashTime(ticks);
		lastFlash = clock;
	}

	/** A bolt from the server: close strikes flash the sky; colossal ones flash the screen and shake the camera. */
	static void onBolt(Vec3 a, Vec3 b, int style) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		double dist = Math.sqrt(mc.player.distanceToSqr(b));
		if (style == BoltPayload.COLOSSAL) {
			flash(mc.level, 3);
			if (!mc.options.hideLightningFlash().get()) CameraShake.flash(0.55F * fade(dist, 140), 0xFFF4B8);
			if (dist < 120) CameraShake.shake(0.9F * fade(dist, 120));
		} else if (style == BoltPayload.STRIKE && dist < 100 && clock - lastFlash > 18 && inArena(mc.level)) {
			flash(mc.level, 2);
		}
	}

	/** Per Mythrax, every client tick: the breath's crackle; the phase change's flashes. */
	public static void boss(Mythrax m) {
		Minecraft mc = Minecraft.getInstance();
		if (!(m.level() instanceof ClientLevel level) || mc.player == null) return;
		crackle(mc, m);
		int t = m.clientAction == Mythrax.PHASE ? m.actionTicks() : -1;
		if (t < 0) {
			lastPhaseT = -1;
			return;
		}
		double dist = mc.player.distanceTo(m);
		if (lastPhaseT < Mythrax.RISE && t >= Mythrax.RISE && dist < 120) CameraShake.shake(0.35F * fade(dist, 120));
		for (int rv : Mythrax.REVEALS) if (lastPhaseT < rv && t >= rv) flash(level, 2);
		if (lastPhaseT < Mythrax.HUSH && t >= Mythrax.HUSH) THUNDER.clear(); // the storm falls silent
		lastPhaseT = t;
	}

	/** The crackle of the lightning breath: one loop per breathing dragon, at the mouth. */
	private static void crackle(Minecraft mc, Mythrax m) {
		CRACKLE.values().removeIf(LoopSound::isStopped);
		if (m.breathState().x() <= 0.0F) return;
		LoopSound cur = CRACKLE.get(m.getId());
		if (cur != null && !cur.ending()) return;
		LoopSound s = new LoopSound(Dragons.MYTHRAX_CRACKLE, () -> {
			if (m.isRemoved() || m.isDeadOrDying()) return null;
			Vector3fc b = m.breathState();
			return b.x() <= 0.0F ? null : m.at(b.x(), b.y(), 0);
		}, () -> 1.0, 0.35F, 0.25F);
		CRACKLE.put(m.getId(), s);
		mc.getSoundManager().play(s);
	}

	private static float fade(double dist, double range) {
		return (float) Mth.clamp(1.0 - 0.7 * dist / range, 0.3, 1.0);
	}
}
