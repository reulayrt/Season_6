package net.season6.dragons.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.joml.Vector3fc;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.Dragons;
import net.season6.dragons.arena.PlayerState;
import net.season6.dragons.boss.Ender;
import net.season6.dragons.net.VoidPayload;
import net.season6.dragons.pet.DragonPet;
import net.season6.dragons.pet.PetKind;

/**
 * The Ascendant's void on each client (1.17.0), from {@link VoidPayload}s: singularities (each pulls the local player
 * toward it, sideways, while it lasts; light is drawn into it, swirling; it hums; the attack ones burst at the end),
 * rifts (tears into the void where it sinks away or bursts out), falling stars and novas. Drawn by {@link VoidRender}
 * through one dragon's renderer: the nearest Ascendant, or with none near, the nearest young Ender Dragon (its own
 * singularities and rifts), so nothing is drawn twice.
 */
public final class VoidFx {
	/** Returned by {@link #drawIn} for a speck that has fallen into a singularity's heart. */
	public static final Vec3 SWALLOWED = new Vec3(0, 0, 0);

	static final class Fx {
		final VoidPayload p;
		final Vec3 at;
		int age;
		LoopSound hum;

		Fx(VoidPayload p) {
			this.p = p;
			this.at = new Vec3(p.x(), p.y(), p.z());
		}

		float k(float partial) {
			return Mth.clamp((age + partial) / Math.max(1, p.life()), 0.0F, 1.0F);
		}
	}

	static final List<Fx> HOLES = new ArrayList<>(), RIFTS = new ArrayList<>(), STARS = new ArrayList<>(), NOVAS = new ArrayList<>(), SHATTERS = new ArrayList<>(),
			PORTALS = new ArrayList<>(), TEARS = new ArrayList<>();
	private static final Map<Integer, LoopSound> BREATH = new HashMap<>(), THEME = new HashMap<>();
	private static int owner = -1, petOwner = -1;

	private VoidFx() {}

	public static boolean active() {
		return !HOLES.isEmpty() || !RIFTS.isEmpty() || !STARS.isEmpty() || !NOVAS.isEmpty() || !SHATTERS.isEmpty() || !PORTALS.isEmpty() || !TEARS.isEmpty();
	}

	/** The Ascendant whose renderer draws the void (one, so it isn't drawn twice). */
	public static boolean owner(Ender e) {
		return e.getId() == owner;
	}

	/** With no Ascendant near, the young Ender Dragon nearest the player draws it (its own singularities and rifts). */
	public static boolean petOwner(DragonPet p) {
		return p.getId() == petOwner;
	}

	public static void add(VoidPayload p) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		Fx f = new Fx(p);
		switch (p.kind()) {
			case VoidPayload.HOLE -> {
				HOLES.add(f);
				// a deep hum while it lasts, heard further for the big ones
				double loud = Math.max(1.0, Math.min(4.0, p.size() * 0.8));
				f.hum = new LoopSound(Dragons.ENDER_HUM, () -> HOLES.contains(f) ? f.at : null, () -> loud, 0.2F, 0.15F);
				mc.getSoundManager().play(f.hum);
			}
			case VoidPayload.RIFT -> {
				RIFTS.add(f);
				jolt(mc, f.at, 12.0, 0.3F);
			}
			case VoidPayload.PORTAL -> {
				PORTALS.add(f);
				jolt(mc, f.at, 10.0 + p.size() * 2.0, 0.35F);
			}
			case VoidPayload.TEAR -> {
				if (p.size() <= 0.0F) {
					// close the tears near here now (the trial ended)
					for (Fx t : TEARS) if (t.at.distanceTo(f.at) < 400 && t.age < t.p.life() - TEAR_CLOSE) t.age = t.p.life() - TEAR_CLOSE;
					return;
				}
				TEARS.add(f);
			}
			case VoidPayload.STAR -> STARS.add(f);
			case VoidPayload.NOVA -> {
				NOVAS.add(f);
				if (mc.player != null && p.size() >= 20.0F) {
					double dist = mc.player.position().distanceTo(f.at);
					if (dist < 90 && !mc.options.hideLightningFlash().get()) CameraShake.flash(0.5F * (float) Mth.clamp(1.0 - dist / 120.0, 0.3, 1.0), 0xC9A2FF);
					if (dist < 80) CameraShake.shake((float) Mth.clamp(1.0 - dist / 90.0, 0.25, 1.0) * (p.size() >= 40.0F ? 1.0F : 0.5F));
				}
			}
			case VoidPayload.SHATTER -> {
				SHATTERS.add(f);
				shatter(mc, mc.level, f);
			}
			default -> {}
		}
	}

	/** Ticks a tear takes to rip open, and to close. */
	static final int TEAR_OPEN = 50, TEAR_CLOSE = 30;

	/** A jolt of the camera (and for big ones a flash) for a local player within {@code range} of it. */
	private static void jolt(Minecraft mc, Vec3 at, double range, float strength) {
		if (mc.player == null) return;
		double d = mc.player.position().distanceTo(at);
		if (d < range) CameraShake.shake((float) (strength * (1.0 - d / range)));
	}

	/** A portal's facing (the normal of its disc) and two axes in its plane (right, up). */
	static Vec3[] portalAxes(VoidPayload p) {
		double y = p.reach() * Mth.DEG_TO_RAD, pi = p.pull() * Mth.DEG_TO_RAD;
		Vec3 n = new Vec3(-Math.sin(y) * Math.cos(pi), Math.sin(pi), Math.cos(y) * Math.cos(pi));
		Vec3 e1 = new Vec3(Math.cos(y), 0.0, Math.sin(y));
		Vec3 e2 = n.cross(e1).normalize();
		return new Vec3[] { n, e1, e2 };
	}

	/** How open a portal is: tearing open over 5 ticks (overshooting a little), snapping shut over its last 6. */
	static float portalOpen(Fx f, float partial) {
		float t = f.age + partial, life = f.p.life();
		float in = Mth.clamp(t / 5.0F, 0.0F, 1.0F);
		in = in < 1.0F ? 1.0F - (1.0F - in) * (1.0F - in) + 0.18F * Mth.sin(in * Mth.PI) : 1.0F;
		return Mth.clamp(Math.min(in, (life - t) / 6.0F), 0.0F, 1.2F);
	}

	/** How open a tear in space is: ripping open over {@link #TEAR_OPEN} ticks, closing over its last {@link #TEAR_CLOSE}. */
	static float tearOpen(Fx f, float partial) {
		float t = f.age + partial, life = f.p.life();
		float in = Mth.clamp(t / TEAR_OPEN, 0.0F, 1.0F);
		in = in * in * (3.0F - 2.0F * in);
		return Mth.clamp(Math.min(in, (life - t) / TEAR_CLOSE), 0.0F, 1.0F);
	}

	/** Light swirling into a portal along its disc, sparks round its rim; a ring of void bursting out as it opens. */
	private static void portalTick(ClientLevel level, Fx f, RandomSource r) {
		float open = portalOpen(f, 0.0F), rad = f.p.size() * 0.5F * open;
		if (rad < 0.2F) return;
		Vec3[] ax = portalAxes(f.p);
		int n = rad > 3.0F ? 4 : 2;
		for (int i = 0; i < n; i++) {
			double a = r.nextDouble() * Mth.TWO_PI, rr = rad * (1.15 + r.nextDouble() * 0.7);
			Vec3 d = ax[1].scale(Math.cos(a)).add(ax[2].scale(Math.sin(a)));
			Vec3 at = f.at.add(d.scale(rr));
			Vec3 tan = ax[1].scale(-Math.sin(a)).add(ax[2].scale(Math.cos(a)));
			Vec3 v = tan.scale(0.12).subtract(d.scale(0.1));
			level.addParticle(Dragons.VOID_MOTE, true, true, at.x, at.y, at.z, v.x, v.y, v.z);
		}
		if (r.nextBoolean()) {
			double a = r.nextDouble() * Mth.TWO_PI;
			Vec3 at = f.at.add(ax[1].scale(Math.cos(a) * rad)).add(ax[2].scale(Math.sin(a) * rad));
			level.addParticle(Dragons.VOID_STAR, true, true, at.x, at.y, at.z, 0, 0, 0);
		}
		if (f.age == 2) for (int i = 0; i < 24; i++) {
			double a = Mth.TWO_PI * i / 24;
			Vec3 d = ax[1].scale(Math.cos(a)).add(ax[2].scale(Math.sin(a)));
			Vec3 at = f.at.add(d.scale(rad));
			level.addParticle(Dragons.VOID_PUFF, true, true, at.x, at.y, at.z, d.x * 0.25, d.y * 0.25, d.z * 0.25);
		}
	}

	/** Sparks racing along the gash as it rips, light and stars drawn into it, void spilling from its edges; a big jolt as it gives. */
	private static void tearTick(Minecraft mc, ClientLevel level, Fx f, RandomSource r) {
		float open = tearOpen(f, 0.0F), h = f.p.size(), w = f.p.pull() * open;
		double yaw = f.p.reach() * Mth.DEG_TO_RAD;
		Vec3 side = new Vec3(Math.cos(yaw), 0.0, Math.sin(yaw));
		if (f.age == 1 && mc.player != null) {
			double d = mc.player.position().distanceTo(f.at);
			if (d < 180) CameraShake.shake((float) Mth.clamp(1.0 - d / 200.0, 0.3, 0.8));
		}
		if (f.age == TEAR_OPEN / 2 && mc.player != null) {
			double d = mc.player.position().distanceTo(f.at);
			if (d < 200 && !mc.options.hideLightningFlash().get()) CameraShake.flash(0.45F * (float) Mth.clamp(1.0 - d / 220.0, 0.25, 1.0), 0xC9A2FF);
			if (d < 200) CameraShake.shake((float) Mth.clamp(1.0 - d / 220.0, 0.35, 1.0));
		}
		float tall = h * (0.15F + 0.85F * Math.min(1.0F, (f.age) / (TEAR_OPEN * 0.6F)));
		if (f.age < TEAR_OPEN) for (int i = 0; i < 6; i++) {
			// the ends of the rip, racing up and down
			double y = (r.nextBoolean() ? 1 : -1) * tall * 0.5 * (0.85 + r.nextDouble() * 0.15);
			Vec3 at = f.at.add(0, y, 0).add(side.scale(r.nextGaussian() * 0.6));
			level.addParticle(r.nextInt(3) == 0 ? ParticleTypes.END_ROD : Dragons.VOID_STAR, true, true, at.x, at.y, at.z, r.nextGaussian() * 0.15, r.nextGaussian() * 0.15, r.nextGaussian() * 0.15);
		}
		if (open < 0.05F) return;
		for (int i = 0; i < 5; i++) {
			// light drawn in from all round
			Vec3 d = new Vec3(r.nextGaussian(), r.nextGaussian() * 0.8, r.nextGaussian()).normalize();
			Vec3 at = f.at.add(d.scale(h * (0.45 + r.nextDouble() * 0.5)));
			Vec3 v = f.at.subtract(at).normalize().scale(0.35 + r.nextDouble() * 0.3);
			level.addParticle(Dragons.VOID_MOTE, true, true, at.x, at.y, at.z, v.x, v.y, v.z);
		}
		for (int i = 0; i < 3; i++) {
			// void spilling from its lips
			double y = (r.nextDouble() - 0.5) * h, k = Math.cos(Math.PI * y / h);
			Vec3 at = f.at.add(0, y, 0).add(side.scale((r.nextBoolean() ? 1 : -1) * w * 0.5 * k));
			level.addParticle(Dragons.VOID_PUFF, true, true, at.x, at.y, at.z, r.nextGaussian() * 0.05, 0.02, r.nextGaussian() * 0.05);
		}
		if (r.nextBoolean()) {
			Vec3 at = f.at.add(0, (r.nextDouble() - 0.5) * h * 0.8, 0).add(side.scale(r.nextGaussian() * w * 0.15));
			level.addParticle(Dragons.VOID_STAR, true, true, at.x, at.y, at.z, 0, 0, 0);
		}
	}

	/** A trial crystal bursting: a burst of its colour, shards falling, a flash and a jolt close by. */
	private static void shatter(Minecraft mc, ClientLevel level, Fx f) {
		RandomSource r = level.getRandom();
		int rgb = f.p.seed() & 0xFFFFFF;
		DustParticleOptions dust = new DustParticleOptions(rgb, 2.6F), small = new DustParticleOptions(rgb, 1.2F);
		for (int i = 0; i < 70; i++) {
			Vec3 d = new Vec3(r.nextGaussian(), r.nextGaussian() * 0.7 + 0.25, r.nextGaussian()).normalize().scale(0.2 + r.nextDouble() * 0.6);
			level.addParticle(i % 2 == 0 ? dust : small, true, true, f.at.x, f.at.y, f.at.z, d.x, d.y, d.z);
		}
		for (int i = 0; i < 24; i++) {
			Vec3 d = new Vec3(r.nextGaussian(), r.nextGaussian() * 0.5 + 0.4, r.nextGaussian()).normalize().scale(0.25 + r.nextDouble() * 0.35);
			level.addParticle(i % 3 == 0 ? Dragons.VOID_STAR : ParticleTypes.END_ROD, true, true, f.at.x, f.at.y, f.at.z, d.x, d.y, d.z);
		}
		if (mc.player == null) return;
		double dist = mc.player.position().distanceTo(f.at);
		if (dist < 60 && !mc.options.hideLightningFlash().get()) CameraShake.flash(0.35F * (float) Mth.clamp(1.0 - dist / 70.0, 0.2, 1.0), rgb);
		if (dist < 50) CameraShake.shake((float) Mth.clamp(1.0 - dist / 55.0, 0.15, 1.0) * 0.6F);
	}

	/**
	 * Where a speck of light at (x, y, z) is drawn this tick: toward the nearest singularity within reach, swirling round
	 * it; {@link #SWALLOWED} once it reaches the heart; null with none near.
	 */
	public static Vec3 drawIn(double x, double y, double z) {
		for (Fx f : HOLES) {
			double r = Math.max(f.p.reach(), f.p.size() * 7.0);
			double dx = f.at.x - x, dy = f.at.y - y, dz = f.at.z - z;
			double d2 = dx * dx + dy * dy + dz * dz;
			if (d2 > r * r) continue;
			double d = Math.sqrt(d2);
			if (d < f.p.size() * 0.45) return SWALLOWED;
			double k = 1.0 - d / r;
			double in = 0.012 + 0.05 * k * k, swirl = 0.03 * k;
			// in toward the heart, round it (about the vertical), flattening toward its disc
			return new Vec3(dx / d * in + dz / d * swirl, dy / d * in * 1.4, dz / d * in - dx / d * swirl);
		}
		return null;
	}

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null || mc.player == null) {
			HOLES.clear();
			RIFTS.clear();
			STARS.clear();
			NOVAS.clear();
			SHATTERS.clear();
			owner = petOwner = -1;
			return;
		}
		if (mc.isPaused()) return;
		pickOwner(mc, level);
		RandomSource r = level.getRandom();
		pull(mc.player);
		for (Iterator<Fx> it = HOLES.iterator(); it.hasNext(); ) {
			Fx f = it.next();
			if (++f.age > f.p.life()) {
				it.remove();
				if (f.p.reach() > 0.0F) burst(mc, level, f.at, f.p.size() * 2.2, 26, r);
				continue;
			}
			holeTick(level, f, r);
		}
		for (Iterator<Fx> it = RIFTS.iterator(); it.hasNext(); ) {
			Fx f = it.next();
			if (++f.age > f.p.life()) {
				it.remove();
				continue;
			}
			riftTick(level, f, r);
		}
		for (Iterator<Fx> it = STARS.iterator(); it.hasNext(); ) {
			Fx f = it.next();
			if (++f.age >= f.p.life()) {
				it.remove();
				Vec3 g = starTo(f);
				burst(mc, level, g.add(0, 0.4, 0), 2.6, 18, r);
				NOVAS.add(new Fx(new VoidPayload(VoidPayload.NOVA, g.x, g.y + 0.5, g.z, 5.0F, 0, 0, 9, 0)));
				continue;
			}
			Vec3 at = starAt(f, 0.0F);
			for (int i = 0; i < 2; i++)
				level.addParticle(Dragons.VOID_STAR, true, true, at.x + r.nextGaussian() * 0.15, at.y + r.nextGaussian() * 0.15, at.z + r.nextGaussian() * 0.15, 0, 0, 0);
			level.addParticle(Dragons.VOID_PUFF, true, true, at.x, at.y, at.z, r.nextGaussian() * 0.02, r.nextGaussian() * 0.02, r.nextGaussian() * 0.02);
		}
		for (Iterator<Fx> it = SHATTERS.iterator(); it.hasNext(); ) {
			Fx f = it.next();
			if (++f.age > f.p.life()) {
				it.remove();
				continue;
			}
			// motes of its colour rising up its pillar of light
			if (f.age < 30 && f.age % 2 == 0) {
				DustParticleOptions dust = new DustParticleOptions(f.p.seed() & 0xFFFFFF, 1.8F);
				level.addParticle(dust, true, true, f.at.x + r.nextGaussian() * 0.6, f.at.y + r.nextDouble() * 20, f.at.z + r.nextGaussian() * 0.6, 0, 0.3, 0);
			}
		}
		for (Iterator<Fx> it = PORTALS.iterator(); it.hasNext(); ) {
			Fx f = it.next();
			if (++f.age > f.p.life()) {
				it.remove();
				continue;
			}
			portalTick(level, f, r);
		}
		for (Iterator<Fx> it = TEARS.iterator(); it.hasNext(); ) {
			Fx f = it.next();
			if (++f.age > f.p.life()) {
				it.remove();
				continue;
			}
			tearTick(mc, level, f, r);
		}
		for (Iterator<Fx> it = NOVAS.iterator(); it.hasNext(); ) {
			Fx f = it.next();
			if (++f.age > f.p.life()) it.remove();
			else if (f.age == 1 && f.p.size() >= 10.0F) ring(level, f.at, f.p.size() * 0.35, 40, 0.6 + f.p.size() * 0.02, r);
		}
	}

	private static void pickOwner(Minecraft mc, ClientLevel level) {
		owner = -1;
		petOwner = -1;
		double best = Double.MAX_VALUE;
		for (Ender e : level.getEntitiesOfClass(Ender.class, mc.player.getBoundingBox().inflate(256.0))) {
			double d = e.distanceToSqr(mc.player);
			if (d < best) {
				best = d;
				owner = e.getId();
			}
		}
		if (owner < 0 && active()) {
			double near = Double.MAX_VALUE;
			for (DragonPet p : level.getEntitiesOfClass(DragonPet.class, mc.player.getBoundingBox().inflate(160.0), p -> p.kind == PetKind.ENDER)) {
				double d = p.distanceToSqr(mc.player);
				if (d < near) {
					near = d;
					petOwner = p.getId();
				}
			}
		}
	}

	/**
	 * Each singularity with a reach pulls the local player toward it, sideways only: harder close in, a third as hard in
	 * the air. Sprinting away gets you out of the attack ones (pull 0.085 at most).
	 */
	private static void pull(LocalPlayer pl) {
		if (pl.isSpectator() || pl.isCreative() || pl.getAbilities().flying || !pl.isAlive() || PlayerState.isDowned(pl)) return;
		double ax = 0.0, az = 0.0;
		for (Fx f : HOLES) {
			float reach = f.p.reach();
			if (reach <= 0.0F || f.age < 4) continue;
			double dx = f.at.x - pl.getX(), dz = f.at.z - pl.getZ();
			double dy = Math.abs(f.at.y - (pl.getY() + 1.0));
			double d = Math.sqrt(dx * dx + dz * dz);
			if (d >= reach || d < 0.4 || dy > reach * 0.6) continue;
			double acc = f.p.pull() * (0.4 + 0.6 * (1.0 - d / reach));
			// it lets go as it ends
			acc *= Math.min(1.0, (f.p.life() - f.age) / 6.0);
			ax += dx / d * acc;
			az += dz / d * acc;
		}
		if (ax == 0.0 && az == 0.0) return;
		double air = pl.onGround() ? 1.0 : 0.35;
		pl.setDeltaMovement(pl.getDeltaMovement().add(ax * air, 0.0, az * air));
	}

	/** Light drawn in from all round, twinkles at its edge. */
	private static void holeTick(ClientLevel level, Fx f, RandomSource r) {
		float size = f.p.size();
		int n = size >= 3.0F ? 4 : 2;
		for (int i = 0; i < n; i++) {
			Vec3 d = new Vec3(r.nextGaussian(), r.nextGaussian() * 0.4, r.nextGaussian()).normalize();
			double rad = size * (2.0 + r.nextDouble() * 4.5);
			Vec3 at = f.at.add(d.scale(rad));
			Vec3 tan = new Vec3(d.z, 0.0, -d.x).scale(0.06 + r.nextDouble() * 0.06);
			level.addParticle(Dragons.VOID_MOTE, true, true, at.x, at.y, at.z, tan.x, tan.y, tan.z);
		}
		if (r.nextInt(3) == 0) {
			Vec3 d = new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).normalize().scale(size * (0.7 + r.nextDouble() * 0.5));
			level.addParticle(Dragons.VOID_STAR, true, true, f.at.x + d.x, f.at.y + d.y, f.at.z + d.z, 0, 0, 0);
		}
		if (f.p.reach() > 0.0F && f.age % 2 == 0) {
			// dark wisps dragged across the floor toward it
			double a = r.nextDouble() * Mth.TWO_PI, rr = f.p.reach() * (0.4 + r.nextDouble() * 0.6);
			Vec3 at = new Vec3(f.at.x + Math.cos(a) * rr, f.at.y - 1.2, f.at.z + Math.sin(a) * rr);
			Vec3 v = f.at.subtract(at).normalize().scale(0.25);
			level.addParticle(Dragons.VOID_PUFF, true, true, at.x, at.y, at.z, v.x, 0.0, v.z);
		}
	}

	/** Void spilling from the tear's edges, stars inside it. */
	private static void riftTick(ClientLevel level, Fx f, RandomSource r) {
		float h = f.p.size(), open = riftOpen(f, 0.0F);
		if (open < 0.1F) return;
		double yaw = f.p.reach() * Mth.DEG_TO_RAD;
		Vec3 side = new Vec3(Math.cos(yaw), 0.0, Math.sin(yaw));
		for (int i = 0; i < 3; i++) {
			double y = r.nextDouble() * h, w = h * 0.2 * open * Math.sin(Math.PI * y / h);
			Vec3 at = f.at.add(side.scale((r.nextBoolean() ? 1 : -1) * w)).add(0, y, 0);
			level.addParticle(Dragons.VOID_PUFF, true, true, at.x, at.y, at.z, r.nextGaussian() * 0.03, 0.02, r.nextGaussian() * 0.03);
		}
		if (r.nextBoolean()) {
			Vec3 at = f.at.add(side.scale(r.nextGaussian() * h * 0.06 * open)).add(0, r.nextDouble() * h, 0);
			level.addParticle(Dragons.VOID_STAR, true, true, at.x, at.y, at.z, 0, 0, 0);
		}
	}

	/** How open a rift is: tearing open over 4 ticks, closing over its last 6. */
	static float riftOpen(Fx f, float partial) {
		float t = f.age + partial, life = f.p.life();
		return Mth.clamp(Math.min(t / 4.0F, (life - t) / 6.0F), 0.0F, 1.0F);
	}

	/** Where a falling star lands. */
	static Vec3 starTo(Fx f) {
		return new Vec3(f.p.x() + f.p.size(), f.p.reach(), f.p.z() + f.p.pull());
	}

	/** Where a falling star is: speeding up as it falls, on a slight curve. */
	static Vec3 starAt(Fx f, float partial) {
		float k = f.k(partial);
		double e = k * k * 0.55 + k * 0.45;
		Vec3 to = starTo(f);
		Vec3 p = f.at.lerp(to, e);
		return p.add(0, Math.sin(Math.PI * e) * 1.5, 0);
	}

	/** A burst of void and stars outward from a point; close by, a little shake. */
	private static void burst(Minecraft mc, ClientLevel level, Vec3 at, double speed, int n, RandomSource r) {
		for (int i = 0; i < n; i++) {
			Vec3 d = new Vec3(r.nextGaussian(), r.nextGaussian() * 0.6 + 0.2, r.nextGaussian()).normalize().scale(speed * (0.05 + r.nextDouble() * 0.12));
			level.addParticle(i % 3 == 0 ? Dragons.VOID_STAR : Dragons.VOID_PUFF, true, true, at.x, at.y, at.z, d.x, d.y, d.z);
		}
		if (mc.player != null) {
			double dist = mc.player.position().distanceTo(at);
			if (dist < 14.0) CameraShake.shake((float) (0.35 * (1.0 - dist / 14.0)));
		}
	}

	/** A ring of void rolling outward along the floor. */
	private static void ring(ClientLevel level, Vec3 at, double r0, int n, double speed, RandomSource r) {
		for (int i = 0; i < n; i++) {
			double a = Mth.TWO_PI * i / n + r.nextDouble() * 0.1;
			double c = Math.cos(a), s = Math.sin(a);
			level.addParticle(Dragons.VOID_PUFF, true, true, at.x + c * r0, at.y, at.z + s * r0, c * speed, 0.0, s * speed);
		}
	}

	/**
	 * Its theme (1.22.0): the void's drone, a deep cluster of tones with an eerie shimmer (the end portal's chord that its
	 * singularities open with, held), sung round it the whole fight: faint while it sleeps, louder once it wakes, full in
	 * phase 2, swelling through the eclipse and the collapse; fading out as it dies.
	 */
	private static void theme(Minecraft mc, Ender e) {
		THEME.values().removeIf(LoopSound::isStopped);
		LoopSound cur = THEME.get(e.getId());
		if (cur != null && !cur.ending()) return;
		if (e.isDeadOrDying()) return;
		LoopSound s = new LoopSound(Dragons.ENDER_DRONE, () -> e.isRemoved() ? null : e.position().add(0, 3, 0), () -> themeVolume(e), 0.012F, 0.02F);
		THEME.put(e.getId(), s);
		mc.getSoundManager().play(s);
	}

	private static double themeVolume(Ender e) {
		if (e.isRemoved() || e.isDeadOrDying()) return -1.0;
		int a = e.clientAction;
		if (a == Ender.PHASE || a == Ender.ECLIPSE) return 1.25;
		return switch (e.phase()) {
			case 0 -> 0.3;
			case 1 -> 0.6;
			default -> 0.95;
		};
	}

	/** Per Ascendant, every client tick: the breath's roar at its mouth while it lasts. */
	public static void boss(Ender e) {
		Minecraft mc = Minecraft.getInstance();
		if (!(e.level() instanceof ClientLevel) || mc.player == null) return;
		theme(mc, e);
		BREATH.values().removeIf(LoopSound::isStopped);
		if (e.breathState().x() <= 0.0F) return;
		LoopSound cur = BREATH.get(e.getId());
		if (cur != null && !cur.ending()) return;
		LoopSound s = new LoopSound(Dragons.ENDER_BREATH, () -> {
			if (e.isRemoved() || e.isDeadOrDying()) return null;
			Vector3fc b = e.breathState();
			return b.x() <= 0.0F ? null : e.at(b.x(), b.y(), 0);
		}, () -> 1.4, 0.3F, 0.2F);
		BREATH.put(e.getId(), s);
		mc.getSoundManager().play(s);
	}
}
