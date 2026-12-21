package net.season6.dragons.pet;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.season6.dragons.Dragons;
import net.season6.dragons.block.DragonFireBlock;
import net.season6.dragons.boss.DragonBoss;
import net.season6.dragons.net.BoltPayload;
import net.season6.dragons.net.ShotPayload;
import net.season6.dragons.net.VoidPayload;

/**
 * What a dragon does with the moves it has learned ({@link PetSkills}): the passive bite and scale effects, and the
 * active moves, each a short timed sequence ({@link Running}) the dragon plays instead of biting, with its own
 * cooldown and a short gap after every move. Effects reuse the bosses' particles, fireballs ({@link ShotPayload}) and
 * lightning ({@link BoltPayload}); all of it only hurts enemies ({@link #isEnemy}): never its owner, the owner's pets or
 * other players (unless a player is its target). Its breath is the centre of it: used most, also from the air (hovering
 * over the target), in strafing runs and the element's sky siege ({@link Strafe}), and made stronger by the Breath
 * branch (Deep Breath: longer and sooner, Lingering Breath: ground that keeps burning, rimed or charged ({@link Patch}),
 * Fierce Breath: harder and more of its element).
 */
public final class PetMoves {
	/** Ticks between two moves (it bites in between). */
	private static final int GAP = 30;

	private PetMoves() {
	}

	// ---- who gets hurt -------------------------------------------------------------------------------------------

	/** Whether pet's moves may hurt e: its target, monsters, and mobs going after its owner or it. */
	static boolean isEnemy(DragonPet pet, LivingEntity e) {
		if (e == pet || !e.isAlive() || e instanceof ArmorStand || !e.isAttackable()) return false;
		LivingEntity owner = pet.getOwner();
		if (e == owner) return false;
		if (e instanceof OwnableEntity o && pet.getOwnerReference() != null && o.getOwnerReference() != null
				&& pet.getOwnerReference().getUUID().equals(o.getOwnerReference().getUUID())) return false;
		if (e == pet.getTarget()) return true;
		if (e instanceof Player) return false;
		if (e instanceof Enemy) return true;
		return e instanceof Mob m && (m.getTarget() == owner && owner != null || m.getTarget() == pet);
	}

	static List<LivingEntity> enemies(DragonPet pet, ServerLevel level, Vec3 c, double r) {
		List<LivingEntity> out = new ArrayList<>();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r)))
			if (isEnemy(pet, e) && e.position().add(0, e.getBbHeight() / 2, 0).distanceToSqr(c) <= r * r) out.add(e);
		return out;
	}

	private static Vec3 mid(LivingEntity e) {
		return e.position().add(0, e.getBbHeight() * 0.55, 0);
	}

	/** Roughly where its mouth is: in front of its eyes, the way it looks. */
	static Vec3 mouth(DragonPet pet) {
		Vec3 look = Vec3.directionFromRotation(0.0F, pet.getYHeadRot());
		return pet.getEyePosition().add(look.scale(pet.getBbWidth() * 0.7));
	}

	private static float dmg(DragonPet pet, double mult) {
		return (float) (pet.attack() * mult);
	}

	// ---- effects -----------------------------------------------------------------------------------------------

	private static void p(ServerLevel level, ParticleOptions type, Vec3 at, int n, double spread, double speed) {
		level.sendParticles(type, at.x, at.y, at.z, n, spread, spread, spread, speed);
	}

	/** One particle with a velocity (count 0: dx/dy/dz is the motion). */
	private static void shoot(ServerLevel level, ParticleOptions type, Vec3 at, Vec3 v) {
		level.sendParticles(type, at.x, at.y, at.z, 0, v.x, v.y, v.z, 1.0);
	}

	private static void radial(ServerLevel level, ParticleOptions type, Vec3 c, int n, double speed, double up) {
		for (int i = 0; i < n; i++) {
			double a = i * Mth.TWO_PI / n;
			shoot(level, type, c, new Vec3(Math.cos(a) * speed, up, Math.sin(a) * speed));
		}
	}

	private static void column(ServerLevel level, Vec3 at, double height) {
		level.sendParticles(Dragons.FIRE_COLUMN, true, true, at.x, at.y, at.z, 0, 0.0, 1.0, 0.0, height);
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.NEUTRAL, volume, pitch);
	}

	static void bolt(ServerLevel level, Vec3 a, Vec3 b, float width, int life, int style) {
		BoltPayload pl = new BoltPayload(a.x, a.y, a.z, b.x, b.y, b.z, width, life, level.getRandom().nextInt(), style);
		for (ServerPlayer p : level.players())
			if ((p.distanceToSqr(a) < 160 * 160 || p.distanceToSqr(b) < 160 * 160) && ServerPlayNetworking.canSend(p, BoltPayload.TYPE))
				ServerPlayNetworking.send(p, pl);
	}

	private static void burn(LivingEntity e, float seconds) {
		if (!e.fireImmune()) e.igniteForSeconds(seconds);
	}

	private static void chill(LivingEntity e, int freeze, int slowTicks, int slowLevel) {
		if (e.canFreeze()) e.setTicksFrozen(Math.min(e.getTicksRequiredToFreeze() + 100, Math.max(e.getTicksFrozen(), 0) + freeze));
		if (slowTicks > 0) e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, slowTicks, slowLevel));
	}

	private static void push(LivingEntity e, Vec3 from, double out, double up) {
		Vec3 d = e.position().subtract(from);
		double h = Math.sqrt(d.x * d.x + d.z * d.z);
		if (h < 1.0E-3) d = new Vec3(1, 0, 0);
		else d = new Vec3(d.x / h, 0, d.z / h);
		double res = 1.0 - Mth.clamp(e.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE), 0.0, 1.0);
		if (res <= 0.0) return;
		DragonBoss.fling(e, d.x * out * res, up * res, d.z * out * res);
		DragonBoss.throwNow(e);
	}

	/** Free blocks straight up from c (at most 8). */
	private static int headroom(ServerLevel level, Vec3 c) {
		BlockPos p = BlockPos.containing(c);
		int n = 0;
		while (n < 8 && level.getBlockState(p.above(n)).getCollisionShape(level, p.above(n)).isEmpty()) n++;
		return n;
	}

	/** Horizontal unit vector from a to b (or the way pet faces when they're on top of each other). */
	private static Vec3 flat(DragonPet pet, Vec3 a, Vec3 b) {
		Vec3 d = new Vec3(b.x - a.x, 0.0, b.z - a.z);
		return d.lengthSqr() > 0.25 ? d.normalize() : Vec3.directionFromRotation(0.0F, pet.getYRot());
	}

	private static Vec3 turn(Vec3 d, double rad) {
		double c = Math.cos(rad), s = Math.sin(rad);
		return new Vec3(d.x * c - d.z * s, 0.0, d.x * s + d.z * c);
	}

	/** Flies it toward to at up to pace blocks a tick ({@link PetFlight}: keeping its momentum, turning along an arc); braking, it stops there. */
	private static void flyTo(DragonPet pet, Vec3 to, double pace, boolean brake) {
		pet.flight().toward(to, pace, brake);
	}

	// ---- breath upgrades (the Breath branch) ---------------------------------------------------------------------

	/** How far its breath reaches: the element breath's own length, +1.5 a rank of Deep Breath, +2 breathing down from the air. */
	static double breathLen(DragonPet pet, String id, boolean air) {
		double base = id.equals("lightning_breath") ? 8.0 + 2.0 * pet.rank(id) : 5.0 + pet.rank(id);
		return base + 1.5 * pet.rank("deep_breath") + (air ? 2.0 : 0.0);
	}

	/** Fierce Breath: +25% breath damage a rank. */
	static double fierce(DragonPet pet) {
		return 1.0 + 0.25 * pet.rank("fierce_breath");
	}

	/** A hit of its breath: the damage and its element (fire burns, frost slows and freezes, lightning sparks; Fierce
	 *  Breath burns longer, slows harder and arcs on to other enemies). */
	static void breathHit(DragonPet pet, ServerLevel level, LivingEntity e, float amount, int rank) {
		int f = pet.rank("fierce_breath");
		pet.hit(level, e, amount);
		switch (pet.kind.element) {
			case FIRE -> burn(e, 3 + rank + 2 * f);
			case FROST -> chill(e, 50 + 25 * f, 50 + 20 * f, Math.min(2, (rank >= 3 ? 1 : 0) + f));
			case STORM -> {
				p(level, Dragons.SPARK, mid(e), 4, 0.3, 0.15);
				if (f > 0) arcOn(pet, level, e, amount * 0.5F, f);
			}
			case VOID -> {
				// the void drags at it: slowed, weakened with Fierce Breath
				e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 50 + 20 * f, Math.min(2, (rank >= 3 ? 1 : 0) + f)));
				if (f > 0) e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, f - 1));
				p(level, Dragons.VOID_STAR, mid(e), 3, 0.3, 0.08);
			}
		}
	}

	/** Lightning jumps from e to up to n other enemies within 4 blocks. */
	private static void arcOn(DragonPet pet, ServerLevel level, LivingEntity e, float amount, int n) {
		List<LivingEntity> near = enemies(pet, level, mid(e), 4.0);
		near.remove(e);
		near.sort((a, b) -> Double.compare(a.distanceToSqr(e), b.distanceToSqr(e)));
		for (int i = 0; i < Math.min(n, near.size()); i++) {
			LivingEntity o = near.get(i);
			bolt(level, mid(e), mid(o), 0.05F, 4, BoltPayload.ARC);
			pet.hit(level, o, amount);
		}
	}

	/** Where its breath meets the ground (or ends) from m along dir, len blocks out. */
	private static Vec3 landing(ServerLevel level, DragonPet pet, Vec3 m, Vec3 dir, double len) {
		Vec3 end = m.add(dir.scale(len));
		var hit = level.clip(new ClipContext(m, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, pet));
		return hit.getType() == HitResult.Type.MISS ? end : hit.getLocation();
	}

	/** Ground its breath leaves burning, rimed or charged for a while (Lingering Breath; 3 s, rank 2: 5 s). */
	static final class Patch {
		final Vec3 at;
		final int until;

		Patch(Vec3 at, int until) {
			this.at = at;
			this.until = until;
		}
	}

	static final double PATCH_R = 1.6;

	/** Leaves a patch where its breath lands, if it has Lingering Breath and none is right there already. */
	static void leave(DragonPet pet, ServerLevel level, Vec3 at) {
		int r = pet.rank("lingering_breath");
		if (r <= 0) return;
		for (Patch q : pet.patches) if (q.at.distanceToSqr(at) < 1.4 * 1.4) return;
		int life = r >= 2 ? 100 : 60;
		if (pet.patches.size() >= 16) pet.patches.remove(0);
		pet.patches.add(new Patch(at, pet.tickCount + life));
		switch (pet.kind.element) {
			case FIRE -> DragonFireBlock.igniteDisc(level, at, 1.2, life, level.getRandom());
			case FROST -> p(level, Dragons.FROST_GLINT, at.add(0, 0.2, 0), 6, 0.6, 0.02);
			case STORM -> p(level, Dragons.SPARK, at.add(0, 0.2, 0), 8, 0.6, 0.1);
			case VOID -> p(level, Dragons.VOID_PUFF, at.add(0, 0.3, 0), 3, 0.6, 0.01);
		}
	}

	/** Patches hurt the enemies on them every half second and keep showing their element. */
	static void tickPatches(DragonPet pet, ServerLevel level) {
		var rnd = level.getRandom();
		boolean pulse = pet.tickCount % 10 == 0;
		Set<LivingEntity> done = new HashSet<>();
		for (Iterator<Patch> it = pet.patches.iterator(); it.hasNext(); ) {
			Patch q = it.next();
			if (pet.tickCount >= q.until) {
				it.remove();
				continue;
			}
			Vec3 c = q.at;
			switch (pet.kind.element) {
				case FIRE -> {
					if (pet.tickCount % 4 == 0) p(level, Dragons.EMBER, c.add(0, 0.4, 0), 1, 0.7, 0.03);
				}
				case FROST -> {
					if (pet.tickCount % 3 == 0) p(level, Dragons.FROST_MIST, c.add(0, 0.25, 0), 1, 0.8, 0.004);
					if (pet.tickCount % 5 == 0) p(level, Dragons.FROST_GLINT, c.add(0, 0.3, 0), 1, 0.9, 0.01);
				}
				case STORM -> {
					if (pet.tickCount % 3 == 0) p(level, Dragons.SPARK, c.add(0, 0.2, 0), 2, 0.8, 0.06);
					if (pet.tickCount % 8 == 0) {
						Vec3 a = c.add(rnd.nextGaussian() * 0.7, 0.15, rnd.nextGaussian() * 0.7), b = c.add(rnd.nextGaussian() * 0.7, 0.15, rnd.nextGaussian() * 0.7);
						bolt(level, a, b, 0.04F, 3, BoltPayload.ARC);
					}
				}
				case VOID -> {
					if (pet.tickCount % 4 == 0) p(level, Dragons.VOID_PUFF, c.add(0, 0.3, 0), 1, 0.7, 0.005);
					if (pet.tickCount % 5 == 0) shoot(level, Dragons.VOID_MOTE, c.add(rnd.nextGaussian() * 0.6, 0.15, rnd.nextGaussian() * 0.6), new Vec3(0, 0.05, 0));
				}
			}
			if (!pulse) continue;
			for (LivingEntity e : enemies(pet, level, c.add(0, 0.5, 0), PATCH_R + 1.0)) {
				if (Math.abs(e.getY() - c.y) > 1.5 || Mth.square(e.getX() - c.x) + Mth.square(e.getZ() - c.z) > PATCH_R * PATCH_R || !done.add(e)) continue;
				float amount = dmg(pet, 0.15 * fierce(pet));
				pet.hit(level, e, amount);
				switch (pet.kind.element) {
					case FIRE -> burn(e, 3);
					case FROST -> chill(e, 40, 30, 1);
					case STORM -> bolt(level, c.add(0, 0.1, 0), mid(e), 0.05F, 3, BoltPayload.ARC);
					case VOID -> e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 1));
				}
			}
		}
	}

	// ---- passives ----------------------------------------------------------------------------------------------

	/** After each bite that lands. */
	static void onBite(DragonPet pet, ServerLevel level, LivingEntity target) {
		int r;
		if ((r = pet.rank("ember_bite")) > 0) {
			burn(target, 2 + 2 * r);
			p(level, Dragons.FLAME, mid(target), 4 + 2 * r, 0.3, 0.02);
		}
		if ((r = pet.rank("frost_bite")) > 0) {
			chill(target, 40 + 30 * r, 40 + 20 * r, r - 1);
			p(level, Dragons.ICE_SHARD, mid(target), 4 + 2 * r, 0.3, 0.1);
		}
		if ((r = pet.rank("static_bite")) > 0) {
			p(level, Dragons.SPARK, mid(target), 6, 0.3, 0.2);
			// an arc jumps to the nearest other enemy
			LivingEntity next = null;
			double best = 6.0 * 6.0;
			for (LivingEntity e : enemies(pet, level, mid(target), 6.0)) {
				double d = e.distanceToSqr(target);
				if (e != target && d < best) {
					best = d;
					next = e;
				}
			}
			if (next != null) {
				bolt(level, mid(target), mid(next), 0.06F, 5, BoltPayload.ARC);
				pet.hit(level, next, dmg(pet, 0.3 * r));
				sound(level, mid(target), Dragons.MYTHRAX_ZAP, 0.5F, 1.7F);
			}
		}
		if ((r = pet.rank("void_bite")) > 0) {
			// the bite drags it toward the void: slowed (rank 3: weakened too), a little more damage from the dark
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40 + 20 * r, r >= 2 ? 1 : 0));
			if (r >= 3) target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0));
			pet.hit(level, target, dmg(pet, 0.12 * r));
			p(level, Dragons.VOID_STAR, mid(target), 3 + 2 * r, 0.3, 0.08);
			p(level, ParticleTypes.REVERSE_PORTAL, mid(target), 6, 0.3, 0.1);
		}
		if ((r = pet.rank("storm_charge")) > 0 && (pet.hitCount() + 1) % (5 - r) == 0) {
			// every 4th (rank 2: 3rd) bite calls a bolt down on the target
			Vec3 c = target.position();
			bolt(level, c.add(level.getRandom().nextGaussian() * 2, 26, level.getRandom().nextGaussian() * 2), c, 0.16F, 7, BoltPayload.STRIKE);
			pet.hit(level, target, dmg(pet, 1.0));
			p(level, Dragons.SPARK, c.add(0, 0.3, 0), 14, 0.5, 0.3);
			sound(level, c, Dragons.MYTHRAX_STRIKE, 0.7F, 1.5F);
		}
	}

	/** When something hits it from close by. */
	static void onHurtBy(DragonPet pet, ServerLevel level, LivingEntity attacker) {
		if (attacker == pet.getOwner() || attacker.distanceToSqr(pet) > 4.5 * 4.5) return;
		int r;
		if ((r = pet.rank("scorching_scales")) > 0) {
			burn(attacker, 2 * r);
			pet.hit(level, attacker, r);
			p(level, Dragons.FLAME, mid(attacker), 5, 0.3, 0.03);
		}
		if ((r = pet.rank("frost_armor")) > 0) {
			chill(attacker, 60, 60, r - 1);
			p(level, Dragons.FROST_GLINT, mid(attacker), 6, 0.4, 0.05);
		}
		if ((r = pet.rank("void_shroud")) > 0) {
			// the dark round it saps whoever strikes it
			attacker.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60 + 20 * r, r - 1));
			attacker.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 0));
			p(level, ParticleTypes.REVERSE_PORTAL, mid(attacker), 10, 0.4, 0.1);
			p(level, Dragons.VOID_PUFF, mid(attacker), 2, 0.3, 0.01);
		}
	}

	// ---- active moves ------------------------------------------------------------------------------------------

	/** A move being played: ticked by the dragon every server tick until it ends. */
	abstract static class Running {
		final DragonPet pet;
		final LivingEntity target;
		final int rank, length;
		int t;

		Running(DragonPet pet, LivingEntity target, int rank, int length) {
			this.pet = pet;
			this.target = target;
			this.rank = rank;
			this.length = length;
		}

		/** Whether the dragon takes off for it. */
		boolean flies() {
			return false;
		}

		/** Keeps it from walking off (the goal holds the move and look controls). */
		boolean holdsStill() {
			return true;
		}

		void tick(ServerLevel level) {
			if (!pet.isAlive()) {
				pet.running = null;
				return;
			}
			// its target is gone (dead, despawned, another dimension): the move ends, so it doesn't breathe at nothing
			// (and, flying, drift off with nobody steering)
			if (!target.isAlive() || target.isRemoved() || target.level() != pet.level()) {
				pet.running = null;
				return;
			}
			if (t < length) pet.getLookControl().setLookAt(target, 30.0F, 30.0F);
			if (flies() && !pet.isFlying()) pet.setFlying(true);
			step(level, t);
			if (++t >= length) pet.running = null;
		}

		abstract void step(ServerLevel level, int t);

		/** Ends the move after this tick. */
		void end() {
			t = length - 1;
		}

		Vec3 aim() {
			return mid(target);
		}
	}

	/** Picks a ready move, plays it. Holds the dragon's movement while it plays. */
	static final class UseMoveGoal extends Goal {
		private final DragonPet pet;

		UseMoveGoal(DragonPet pet) {
			this.pet = pet;
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			if (pet.isOrderedToSit()) return false;
			// a move started from outside (/dragons pet move) runs under this goal too, so following and melee stand aside
			if (pet.running != null) return true;
			if (pet.tickCount < pet.movesReadyAt) return false;
			LivingEntity t = pet.getTarget();
			if (t == null || !t.isAlive() || t.level() != pet.level()) return false;
			Running r = pick(pet, (ServerLevel) pet.level(), t);
			if (r == null) return false;
			pet.running = r;
			return true;
		}

		@Override
		public boolean canContinueToUse() {
			return pet.running != null && !pet.isOrderedToSit();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			if (pet.running != null && pet.running.holdsStill()) pet.getNavigation().stop();
		}

		@Override
		public void stop() {
			pet.running = null;
			pet.movesReadyAt = pet.tickCount + GAP;
		}
	}

	/** Every move id a tree can teach that the dragon plays itself (for {@code /dragons pet move}). */
	static final List<String> MOVES = List.of("tail_sweep", "dive", "fire_breath", "frost_breath", "lightning_breath", "fireball", "magma_bomb",
			"ice_shards", "thunder_step", "inferno", "eruption", "frost_nova", "storm_call", "strafe", "sky_siege", "frost_tempest", "skyrend",
			"void_breath", "rift_step", "singularity", "eclipse");
	private static final String[] ULTIMATES = { "inferno", "eruption", "frost_nova", "storm_call", "singularity", "sky_siege", "frost_tempest", "skyrend",
			"eclipse" };
	private static final String[] BREATHS = { "fire_breath", "frost_breath", "lightning_breath", "void_breath" };
	private static final String[] SPITS = { "fireball", "magma_bomb", "ice_shards" };

	/** Plays a move now (at its learned rank, at least 1), whatever its cooldown: for testing. */
	static boolean force(DragonPet pet, String id, LivingEntity t) {
		Running m = start(pet, id, Math.max(1, pet.rank(id)), t);
		if (m == null) return false;
		pet.running = m;
		return true;
	}

	/**
	 * Which move to play now against t, or null. Ultimates first (when they're worth it: a group or a big foe), then a
	 * random ready one, the breath and the strafing run counted twice (the breath is its main weapon). In the air it
	 * picks what it can do from there (strafing run, dive, breath from above, spits) when it can.
	 */
	static Running pick(DragonPet pet, ServerLevel level, LivingEntity t) {
		double d = pet.distanceTo(t);
		boolean air = pet.isFlying();
		int around = enemies(pet, level, pet.position(), 7.0).size();
		boolean big = around >= 2 || t.getMaxHealth() >= 40.0F;
		for (String u : ULTIMATES) {
			int r = pet.rank(u);
			double reach = switch (u) {
				case "storm_call", "singularity" -> 14.0;
				case "sky_siege", "frost_tempest", "skyrend", "eclipse" -> 18.0;
				default -> 6.0;
			};
			if (r > 0 && pet.ready(u) && big && d < reach) return start(pet, u, r, t);
		}
		List<String> ok = new ArrayList<>(), up = new ArrayList<>();
		// both swing out or climb first, so they work from right next to the target too
		if (has(pet, "strafe") && d < 20.0) add(ok, up, "strafe", 2);
		if (has(pet, "dive") && d > 1.0 && d < 16.0) add(ok, up, "dive", 1);
		for (String b : BREATHS) if (has(pet, b) && d > 1.5 && d < breathLen(pet, b, air) + 0.5) add(ok, up, b, 2);
		for (String s : SPITS) if (has(pet, s) && d > 3.0 && d < 24.0) add(ok, up, s, 1);
		if (has(pet, "tail_sweep") && d < 4.0) add(ok, null, "tail_sweep", 1);
		if (has(pet, "thunder_step") && d > 3.0 && d < 12.0) add(ok, null, "thunder_step", 1);
		if (has(pet, "rift_step") && d > 3.0 && d < 16.0) add(ok, null, "rift_step", 1);
		List<String> from = air && !up.isEmpty() ? up : ok;
		if (from.isEmpty()) return null;
		String id = from.get(level.getRandom().nextInt(from.size()));
		return start(pet, id, pet.rank(id), t);
	}

	private static boolean has(DragonPet pet, String id) {
		return pet.rank(id) > 0 && pet.ready(id);
	}

	private static void add(List<String> ok, List<String> air, String id, int weight) {
		for (int i = 0; i < weight; i++) {
			ok.add(id);
			if (air != null) air.add(id);
		}
	}

	private static Running start(DragonPet pet, String id, int r, LivingEntity t) {
		Running m = switch (id) {
			case "tail_sweep" -> new TailSweep(pet, t, r);
			case "dive" -> new Dive(pet, t, r);
			case "fire_breath" -> new Breath(pet, t, r, PetKind.Element.FIRE);
			case "frost_breath" -> new Breath(pet, t, r, PetKind.Element.FROST);
			case "void_breath" -> new Breath(pet, t, r, PetKind.Element.VOID);
			case "lightning_breath" -> new Beam(pet, t, r);
			case "fireball" -> new Spit(pet, t, r, Spit.FIREBALL);
			case "magma_bomb" -> new Spit(pet, t, r, Spit.BOMB);
			case "ice_shards" -> new Spit(pet, t, r, Spit.SHARDS);
			case "thunder_step" -> new ThunderStep(pet, t, r);
			case "inferno" -> new Inferno(pet, t);
			case "eruption" -> new Eruption(pet, t);
			case "frost_nova" -> new FrostNova(pet, t);
			case "storm_call" -> new StormCall(pet, t);
			case "rift_step" -> new RiftStep(pet, t, r);
			case "singularity" -> new Singularity(pet, t);
			case "strafe" -> new Strafe(pet, t, r, false);
			case "sky_siege", "frost_tempest", "skyrend", "eclipse" -> new Strafe(pet, t, Math.max(1, pet.rank("strafe")), true);
			default -> null;
		};
		if (m == null) return null;
		pet.cooldown(id, cooldown(pet, id, r));
		return m;
	}

	/** Ticks before a move can be used again; Deep Breath brings the breath and the strafing run back sooner. */
	private static int cooldown(DragonPet pet, String id, int r) {
		int deep = pet.rank("deep_breath");
		return switch (id) {
			case "tail_sweep" -> 160;
			case "dive" -> 280;
			case "fire_breath", "frost_breath", "void_breath" -> 150 - 15 * deep;
			case "lightning_breath" -> 140 - 15 * deep;
			case "strafe" -> 240 - 25 * (r - 1) - 10 * deep;
			case "fireball", "ice_shards" -> 140;
			case "magma_bomb" -> 160;
			case "thunder_step", "rift_step" -> 180;
			default -> 600;
		};
	}

	/** Spins and sweeps its tail through everything round it. */
	static final class TailSweep extends Running {
		TailSweep(DragonPet pet, LivingEntity t, int r) {
			super(pet, t, r, 18);
			pet.animate(DragonPet.ACT_SWEEP);
		}

		@Override
		void step(ServerLevel level, int t) {
			if (t == 5) sound(level, pet.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 0.7F);
			if (t != 9) return;
			Vec3 c = pet.position().add(0, pet.getBbHeight() * 0.4, 0);
			for (LivingEntity e : enemies(pet, level, c, 3.5)) {
				pet.hit(level, e, dmg(pet, 0.55 + 0.15 * rank));
				push(e, pet.position(), 0.7, 0.3);
			}
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, c.x, c.y, c.z, 6, 1.4, 0.1, 1.4, 0.0);
		}
	}

	/** Climbs over the target and plunges onto it. */
	static final class Dive extends Running {
		private boolean landed;

		Dive(DragonPet pet, LivingEntity t, int r) {
			super(pet, t, r, 34);
			pet.animate(DragonPet.ACT_DIVE);
		}

		@Override
		boolean flies() {
			return t < 26;
		}

		@Override
		void step(ServerLevel level, int t) {
			Vec3 at = target.position();
			if (t < 12) {
				pet.flight().toward(at.add(0, 6, 0), 0.65, true);
				pet.flight().agile(1.6);
				if (t == 2) sound(level, pet.position(), Dragons.GLACIUS_WINGS, 0.8F, 1.6F);
				return;
			}
			if (!landed && t < 26) {
				Vec3 d = at.add(0, 0.5, 0).subtract(pet.position());
				pet.flight().drive(d.normalize().scale(1.25));
				if (t % 2 == 0) p(level, ParticleTypes.CLOUD, pet.position().add(0, 0.5, 0), 2, 0.2, 0.01);
				if (d.length() < 2.0 || pet.onGround() || t == 25) {
					landed = true;
					Vec3 c = pet.position();
					for (LivingEntity e : enemies(pet, level, c.add(0, 0.6, 0), 2.8)) {
						pet.hit(level, e, dmg(pet, 2.0));
						push(e, c, 0.6, 0.5);
					}
					p(level, ParticleTypes.EXPLOSION, c.add(0, 0.3, 0), 1, 0.0, 0.0);
					radial(level, ParticleTypes.CLOUD, c.add(0, 0.2, 0), 14, 0.35, 0.05);
					sound(level, c, SoundEvents.GENERIC_EXPLODE.value(), 0.6F, 1.5F);
					pet.setDeltaMovement(Vec3.ZERO);
				}
			}
		}
	}

	/**
	 * Holds a breathing dragon that's in the air where it breathes from: it rises to a spot over the target (4.5 blocks
	 * out on its side, 3.5 up, under the ceiling) while it draws breath, then hangs there, drifting after the target.
	 */
	private static void hover(DragonPet pet, LivingEntity target, int t, int charge) {
		Vec3 c = target.position();
		Vec3 out = flat(pet, c, pet.position());
		double up = Mth.clamp(headroom((ServerLevel) pet.level(), c) - pet.getBbHeight() - 0.4, 1.5, 3.5);
		Vec3 spot = c.add(out.scale(4.5)).add(0, up, 0);
		if (!pet.level().noCollision(pet, pet.getDimensions(pet.getPose()).makeBoundingBox(spot))) spot = pet.position();
		flyTo(pet, spot, t < charge ? 0.45 : 0.15, true);
		pet.flight().face(c);
	}

	/**
	 * A cone of fire (or frost) from its mouth, swept a little across the target. On the ground it rears and breathes;
	 * in the air it hangs over the target and breathes down on it (2 blocks farther). Deep Breath: longer, farther;
	 * Fierce Breath: harder; Lingering Breath: the ground it lands on keeps burning or rimed.
	 */
	static final class Breath extends Running {
		private static final int CHARGE = 8;
		private final PetKind.Element el;
		private final boolean airborne;
		private final double len;

		Breath(DragonPet pet, LivingEntity t, int r, PetKind.Element el) {
			super(pet, t, r, 34 + 6 * pet.rank("deep_breath"));
			this.el = el;
			this.airborne = pet.isFlying();
			this.len = breathLen(pet, switch (el) {
				case FROST -> "frost_breath";
				case VOID -> "void_breath";
				default -> "fire_breath";
			}, airborne);
			pet.animate(airborne ? DragonPet.ACT_SOAR : DragonPet.ACT_BREATH);
		}

		@Override
		boolean flies() {
			return airborne;
		}

		@Override
		void step(ServerLevel level, int t) {
			boolean frost = el == PetKind.Element.FROST, dark = el == PetKind.Element.VOID;
			if (airborne) hover(pet, target, t, CHARGE);
			Vec3 m = mouth(pet);
			if (t == 2) sound(level, m, frost ? Dragons.GLACIUS_BREATH_CHARGE : dark ? Dragons.ENDER_CHARGE : Dragons.VORGRATH_BREATH_CHARGE, 0.6F, 1.6F);
			if (t < CHARGE) {
				p(level, frost ? Dragons.FROST_GLINT : dark ? Dragons.VOID_MOTE : Dragons.EMBER, m, 2, 0.15, 0.02);
				return;
			}
			if (t > length - 4) return;
			if (t == CHARGE) sound(level, m, frost ? Dragons.GLACIUS_BREATH : dark ? Dragons.ENDER_BLAST : Dragons.VORGRATH_BREATH, 0.8F, 1.5F);
			// a slow sweep of ±12° across the aim
			Vec3 to = aim().subtract(m).normalize();
			double sway = Math.sin((t - CHARGE) * 0.3) * Math.toRadians(12);
			Vec3 dir = new Vec3(to.x * Math.cos(sway) - to.z * Math.sin(sway), to.y, to.x * Math.sin(sway) + to.z * Math.cos(sway)).normalize();
			var rnd = level.getRandom();
			for (int i = 0; i < 4; i++) {
				Vec3 v = dir.add(rnd.nextGaussian() * 0.08, rnd.nextGaussian() * 0.08, rnd.nextGaussian() * 0.08).normalize().scale(0.55 + rnd.nextDouble() * 0.25 + len * 0.02);
				shoot(level, frost ? Dragons.FROST_BLAST : dark ? Dragons.VOID_PUFF : Dragons.FIRE_BLAST, m, v);
			}
			if (t % 2 == 0) shoot(level, frost ? Dragons.ICE_SHARD : dark ? Dragons.VOID_STAR : Dragons.EMBER, m, dir.scale(0.7));
			Vec3 land = landing(level, pet, m, dir, len);
			if (t % 8 == 0) leave(pet, level, land);
			if (t % 4 != 0) return;
			double cos = Math.cos(Math.toRadians(25));
			for (LivingEntity e : enemies(pet, level, m, len + 1.0)) {
				Vec3 to2 = mid(e).subtract(m);
				double dist = to2.length();
				if (dist > len + 0.5 || dist > 0.5 && to2.normalize().dot(dir) < cos) continue;
				breathHit(pet, level, e, dmg(pet, (0.3 + 0.1 * rank) * fierce(pet)), rank);
			}
			// where it lands
			if (frost) p(level, Dragons.FROST_MIST, land, 2, 0.6, 0.01);
			else if (dark) p(level, Dragons.VOID_PUFF, land.add(0, 0.2, 0), 1, 0.5, 0.01);
			else if (t % 8 == 0) DragonFireBlock.igniteDisc(level, land, 0.9, 50, rnd);
		}
	}

	/** Mythrax's line: a crackling beam from its mouth, short sparks of lightning along it (from the air: aimed down). */
	static final class Beam extends Running {
		private static final int CHARGE = 8;
		private final boolean airborne;
		private final double len;

		Beam(DragonPet pet, LivingEntity t, int r) {
			super(pet, t, r, 30 + 6 * pet.rank("deep_breath"));
			this.airborne = pet.isFlying();
			this.len = breathLen(pet, "lightning_breath", airborne);
			pet.animate(airborne ? DragonPet.ACT_SOAR : DragonPet.ACT_BREATH);
		}

		@Override
		boolean flies() {
			return airborne;
		}

		@Override
		void step(ServerLevel level, int t) {
			if (airborne) hover(pet, target, t, CHARGE);
			Vec3 m = mouth(pet);
			if (t == 0) sound(level, m, Dragons.MYTHRAX_CHARGE, 0.5F, 1.6F);
			if (t < CHARGE) {
				p(level, Dragons.SPARK, m, 3, 0.15, 0.1);
				return;
			}
			if (t > length - 4) return;
			if (t == CHARGE) sound(level, m, Dragons.MYTHRAX_BLAST, 0.6F, 1.5F);
			if (t % 3 != 2) return;
			Vec3 dir = aim().subtract(m).normalize();
			Vec3 end = landing(level, pet, m, dir, len);
			bolt(level, m, end, 0.1F, 4, BoltPayload.ARC);
			p(level, Dragons.SPARK, end, 6, 0.3, 0.2);
			if (t % 6 == 2) sound(level, end, Dragons.MYTHRAX_ZAP, 0.4F, 1.6F);
			if (t % 9 == 2) leave(pet, level, end);
			Vec3 seg = end.subtract(m);
			double segLen = seg.length();
			for (LivingEntity e : enemies(pet, level, m.add(seg.scale(0.5)), segLen / 2 + 1.5)) {
				Vec3 c = mid(e);
				double k = Mth.clamp(c.subtract(m).dot(seg) / (segLen * segLen), 0.0, 1.0);
				if (c.distanceTo(m.add(seg.scale(k))) < 1.3 + e.getBbWidth() / 2) breathHit(pet, level, e, dmg(pet, (0.35 + 0.1 * rank) * fierce(pet)), rank);
			}
		}
	}

	/**
	 * The strafing run, the bosses' breath pass made small: it takes off and swings out behind its side of the target,
	 * sweeps low over it breathing its element down ahead of it (frost and fire as a blast that rakes the ground,
	 * Mythrax's young a beam with strikes following its path) and pulls up past it, so its next move often starts in the
	 * air (breath from above, a dive) before it comes down to bite. The element's sky siege (fire:
	 * Sky Siege, frost: Frost Tempest, lightning: Skyrend) roars, makes three passes from different sides, crossing over
	 * the target, and ends plunging onto it.
	 */
	static final class Strafe extends Running {
		private static final int ROAR = 14, APPROACH = 40, PASS = 30, OUT = 10, CLIMB = 12, PLUNGE = 18;
		private static final int S_ROAR = 0, S_APPROACH = 1, S_PASS = 2, S_OUT = 3, S_CLIMB = 4, S_PLUNGE = 5;
		private final boolean siege;
		private final PetKind.Element element;
		private int passes, stage, stageAt, side = 1;
		private Vec3 from, to, dir;
		private final List<Vec3> strikes = new ArrayList<>();

		Strafe(DragonPet pet, LivingEntity t, int r, boolean siege) {
			super(pet, t, r, 600);
			this.siege = siege;
			this.element = pet.kind.element;
			this.passes = siege ? 3 : 1;
			if (siege) {
				stage = S_ROAR;
				pet.animate(DragonPet.ACT_ROAR);
				pet.playSound(PetSounds.roar(pet.kind), 1.2F, 1.1F);
			} else approach((ServerLevel) pet.level(), flat(pet, pet.position(), t.position()), 0);
		}

		@Override
		boolean flies() {
			return stage != S_ROAR || pet.isFlying();
		}

		private void to(int st, int t) {
			stage = st;
			stageAt = t;
		}

		/** Plans the next pass (in from 8 blocks behind the target along d, 4.5 up under the ceiling, out 7 past it) and flies to its start. */
		private void approach(ServerLevel level, Vec3 d, int t) {
			Vec3 c = target.position();
			double hi = Mth.clamp(headroom(level, c) - pet.getBbHeight() - 0.4, 1.6, 4.5);
			dir = d;
			from = c.subtract(d.scale(8.0)).add(0, hi, 0);
			for (int i = 0; i < 3 && !open(from); i++) from = from.add(0, 1, 0);
			if (!open(from)) from = c.subtract(d.scale(4.0)).add(0, hi, 0);
			to = c.add(d.scale(7.0)).add(0, Math.min(hi, 2.2), 0);
			to(S_APPROACH, t);
			sound(level, pet.position(), Dragons.GLACIUS_WINGS, 0.7F, 1.7F);
		}

		private boolean open(Vec3 at) {
			return pet.level().noCollision(pet, pet.getDimensions(pet.getPose()).makeBoundingBox(at));
		}

		@Override
		void step(ServerLevel level, int t) {
			int k = t - stageAt;
			if (!strikes.isEmpty() && stage != S_PASS && k % 3 == 0) strike(level, strikes.remove(0));
			switch (stage) {
				case S_ROAR -> {
					if (pet.isFlying()) {
						// hangs where it is while it roars
						flyTo(pet, pet.position(), 0.2, true);
						pet.flight().face(target.position());
					}
					if (k == 4) p(level, element == PetKind.Element.FROST ? Dragons.FROST_GLINT : element == PetKind.Element.STORM ? Dragons.SPARK
							: element == PetKind.Element.VOID ? Dragons.VOID_STAR : Dragons.EMBER,
							mouth(pet), 12, 0.4, 0.1);
					if (k >= ROAR) approach(level, flat(pet, pet.position(), target.position()), t);
				}
				case S_APPROACH -> {
					// it swings round onto the line: to a point short of the pass's start first, so it arrives along it
					Vec3 d = from.subtract(pet.position());
					flyTo(pet, d.length() > 3.0 ? from.subtract(dir.scale(2.5)) : from, 0.55, false);
					pet.flight().agile(1.5);
					if (d.length() < 2.0 || k >= APPROACH) {
						to(S_PASS, t);
						pet.animate(DragonPet.ACT_SOAR);
						sound(level, mouth(pet), switch (element) {
							case FROST -> Dragons.GLACIUS_BREATH;
							case STORM -> Dragons.MYTHRAX_BLAST;
							case VOID -> Dragons.ENDER_BLAST;
							default -> Dragons.VORGRATH_BREATH;
						}, 0.8F, 1.5F);
					}
				}
				case S_PASS -> pass(level, k, t);
				case S_OUT -> {
					// pulls up past the target
					Vec3 out = to.add(dir.scale(4.0));
					out = new Vec3(out.x, target.getY() + Mth.clamp(headroom(level, out) - pet.getBbHeight() - 0.4, 1.0, 3.5), out.z);
					flyTo(pet, out, 0.5, false);
					if (k >= OUT) {
						if (strikes.isEmpty()) end();
						else if (k >= OUT + 30) end();
					}
				}
				case S_CLIMB -> {
					Vec3 up = target.position().add(0, Math.min(6.0, headroom(level, target.position()) - pet.getBbHeight() - 0.4), 0);
					flyTo(pet, up, 0.6, true);
					pet.flight().agile(1.5);
					if (k >= CLIMB) {
						to(S_PLUNGE, t);
						sound(level, pet.position(), Dragons.GLACIUS_WINGS, 0.9F, 1.4F);
					}
				}
				case S_PLUNGE -> {
					Vec3 d = target.position().add(0, 0.5, 0).subtract(pet.position());
					pet.flight().drive(d.normalize().scale(1.25));
					if (k % 2 == 0) p(level, ParticleTypes.CLOUD, pet.position().add(0, 0.5, 0), 2, 0.2, 0.01);
					if (d.length() < 2.0 || pet.onGround() || k >= PLUNGE) impact(level);
				}
				default -> end();
			}
		}

		/** One tick of the pass: along the line, breathing down ahead of it. */
		private void pass(ServerLevel level, int k, int t) {
			// along the line at the pass's pace, pulled onto it where it's off
			double u = Math.min(1.0, (k + 1) / (double) PASS);
			Vec3 at = from.add(to.subtract(from).scale(u));
			Vec3 along = to.subtract(from).scale(1.0 / PASS), off = at.subtract(pet.position());
			Vec3 vel = new Vec3(along.x + off.x * 0.25, along.y + PetFlight.arriveY(off.y), along.z + off.z * 0.25);
			if (vel.length() > 1.0) vel = vel.normalize();
			pet.flight().velocity(vel, 0.3);
			pet.flight().agile(1.5);
			if (k >= 2 && k < PASS - 2) {
				Vec3 m = mouth(pet);
				Vec3 aim = new Vec3(dir.x * 0.64, -0.77, dir.z * 0.64);
				Vec3 land = landing(level, pet, m, aim, 9.0);
				pet.getLookControl().setLookAt(land);
				var rnd = level.getRandom();
				switch (element) {
					case FROST -> {
						for (int i = 0; i < 3; i++) shoot(level, Dragons.FROST_BLAST, m, jitter(rnd, aim, 0.07).scale(0.6 + rnd.nextDouble() * 0.25));
						if (k % 2 == 0) shoot(level, Dragons.ICE_SHARD, m, aim.scale(0.75));
						p(level, Dragons.FROST_MIST, land, 2, 0.6, 0.01);
						if (k % 3 == 0) p(level, Dragons.FROST_GLINT, land.add(0, 0.3, 0), 3, 0.5, 0.03);
					}
					case STORM -> {
						if (k % 2 == 0) bolt(level, m, land, 0.1F, 3, BoltPayload.ARC);
						p(level, Dragons.SPARK, land, 4, 0.3, 0.15);
						if (k % 6 == 2) sound(level, land, Dragons.MYTHRAX_ZAP, 0.45F, 1.6F);
						if (k % 7 == 3) strikes.add(land);
					}
					case VOID -> {
						for (int i = 0; i < 3; i++) shoot(level, Dragons.VOID_PUFF, m, jitter(rnd, aim, 0.07).scale(0.6 + rnd.nextDouble() * 0.25));
						if (k % 2 == 0) shoot(level, Dragons.VOID_STAR, m, aim.scale(0.75));
						p(level, Dragons.VOID_MOTE, land.add(0, 0.2, 0), 2, 0.5, 0.03);
					}
					default -> {
						for (int i = 0; i < 3; i++) shoot(level, Dragons.FIRE_BLAST, m, jitter(rnd, aim, 0.07).scale(0.6 + rnd.nextDouble() * 0.25));
						if (k % 2 == 0) shoot(level, Dragons.EMBER, m, aim.scale(0.75));
						p(level, Dragons.FLAME, land.add(0, 0.2, 0), 2, 0.4, 0.02);
						if (k % 5 == 0) DragonFireBlock.igniteDisc(level, land, 0.9, 40, rnd);
					}
				}
				if (k % 6 == 0) leave(pet, level, land);
				if (k % 3 == 0) {
					double r = 2.0 + 0.3 * rank;
					float amount = dmg(pet, (0.35 + 0.1 * rank) * fierce(pet) * (siege ? 1.2 : 1.0));
					for (LivingEntity e : enemies(pet, level, land.add(0, 0.5, 0), r + 1.5)) {
						if (Mth.square(e.getX() - land.x) + Mth.square(e.getZ() - land.z) > r * r || Math.abs(e.getY() - land.y) > 2.5) continue;
						breathHit(pet, level, e, amount, rank);
					}
				}
			}
			if (k + 1 >= PASS) {
				if (--passes > 0 && target.isAlive()) {
					approach(level, turn(dir, side * Math.toRadians(110 + level.getRandom().nextInt(30))), t + 1);
					side = -side;
				} else if (siege && target.isAlive()) {
					to(S_CLIMB, t + 1);
					pet.animate(DragonPet.ACT_DIVE);
				} else to(S_OUT, t + 1);
			}
		}

		private static Vec3 jitter(net.minecraft.util.RandomSource rnd, Vec3 v, double k) {
			return v.add(rnd.nextGaussian() * k, rnd.nextGaussian() * k, rnd.nextGaussian() * k).normalize();
		}

		/** Mythrax's young: a bolt from the sky on a spot its beam raked. */
		private void strike(ServerLevel level, Vec3 c) {
			var rnd = level.getRandom();
			bolt(level, c.add(rnd.nextGaussian() * 1.5, 18, rnd.nextGaussian() * 1.5), c, 0.12F, 6, BoltPayload.STRIKE);
			p(level, Dragons.SPARK, c.add(0, 0.3, 0), 10, 0.4, 0.25);
			sound(level, c, Dragons.MYTHRAX_STRIKE, 0.5F, 1.6F);
			for (LivingEntity e : enemies(pet, level, c.add(0, 0.6, 0), 1.8)) pet.hit(level, e, dmg(pet, 0.6 * fierce(pet)));
		}

		/** The sky siege's end: it lands on the target, its element bursting round it. */
		private void impact(ServerLevel level) {
			Vec3 c = pet.position();
			var rnd = level.getRandom();
			for (LivingEntity e : enemies(pet, level, c.add(0, 0.6, 0), 3.2)) {
				breathHit(pet, level, e, dmg(pet, 1.8 * fierce(pet)), 3);
				push(e, c, 0.7, 0.5);
			}
			switch (element) {
				case FROST -> {
					radial(level, Dragons.ICE_SHARD, c.add(0, 0.3, 0), 18, 0.45, 0.15);
					p(level, Dragons.FROST_MIST, c.add(0, 0.3, 0), 10, 1.5, 0.02);
					sound(level, c, SoundEvents.GLASS_BREAK, 1.0F, 0.8F);
				}
				case STORM -> {
					bolt(level, c.add(0, 22, 0), c, 0.18F, 7, BoltPayload.STRIKE);
					radial(level, Dragons.SPARK, c.add(0, 0.3, 0), 18, 0.5, 0.1);
					sound(level, c, Dragons.MYTHRAX_STRIKE, 0.8F, 1.3F);
				}
				case VOID -> {
					radial(level, Dragons.VOID_STAR, c.add(0, 0.3, 0), 18, 0.5, 0.12);
					radial(level, Dragons.VOID_PUFF, c.add(0, 0.3, 0), 12, 0.35, 0.02);
					p(level, ParticleTypes.REVERSE_PORTAL, c.add(0, 0.5, 0), 30, 1.0, 0.3);
					VoidFxSend.send(level, new VoidPayload(VoidPayload.NOVA, c.x, c.y + 0.6, c.z, 7.0F, 0, 0, 16, rnd.nextInt()));
					sound(level, c, Dragons.ENDER_COLLAPSE, 0.8F, 1.5F);
				}
				default -> {
					column(level, c, 4.0);
					radial(level, Dragons.FIRE_BLAST, c.add(0, 0.3, 0), 14, 0.4, 0.05);
					DragonFireBlock.igniteDisc(level, c, 2.2, 80, rnd);
				}
			}
			radial(level, ParticleTypes.CLOUD, c.add(0, 0.2, 0), 14, 0.35, 0.05);
			sound(level, c, SoundEvents.GENERIC_EXPLODE.value(), 0.6F, 1.4F);
			leave(pet, level, c);
			pet.setDeltaMovement(Vec3.ZERO);
			end();
		}
	}

	/** Spits a fireball, a magma bomb or three ice shards at the target. */
	static final class Spit extends Running {
		static final int FIREBALL = 0, BOMB = 1, SHARDS = 2;
		private final int what;

		Spit(DragonPet pet, LivingEntity t, int r, int what) {
			super(pet, t, r, what == SHARDS ? 16 : 14);
			this.what = what;
			pet.animate(DragonPet.ACT_SPIT);
		}

		@Override
		void step(ServerLevel level, int t) {
			Vec3 m = mouth(pet);
			if (what == SHARDS) {
				if (t == 6 || t == 8 || t == 10) {
					Vec3 to = aim().add(level.getRandom().nextGaussian() * 0.4, level.getRandom().nextGaussian() * 0.3, level.getRandom().nextGaussian() * 0.4);
					Vec3 v = to.subtract(m).normalize().scale(1.4);
					pet.shots.add(new Shot(m, v, 0.0, (int) Math.ceil(m.distanceTo(to) / 1.4) + 6, SHARDS, rank));
					sound(level, m, Dragons.GLACIUS_CRYSTAL, 0.6F, 1.6F + level.getRandom().nextFloat() * 0.3F);
					p(level, Dragons.ICE_SHARD, m, 4, 0.1, 0.1);
				}
				return;
			}
			if (t != 7) return;
			boolean bomb = what == BOMB;
			Vec3 to = target.position().add(0, target.getBbHeight() * 0.3, 0);
			double gravity = bomb ? 0.05 : 0.02;
			double speed = bomb ? 0.8 : 1.2;
			Vec3 d = to.subtract(m);
			double horiz = Math.sqrt(d.x * d.x + d.z * d.z);
			int ticks = Math.max(4, (int) Math.ceil(Math.max(horiz, Math.abs(d.y)) / speed));
			Vec3 v = new Vec3(d.x / ticks, (d.y + gravity * ticks * (ticks + 1) / 2.0) / ticks, d.z / ticks);
			int life = ticks + 6;
			pet.shots.add(new Shot(m, v, gravity, life, what, rank));
			ShotPayload shot = new ShotPayload(m.x, m.y, m.z, v.x, v.y, v.z, (float) gravity, life, bomb);
			for (ServerPlayer pl : level.players())
				if (pl.distanceToSqr(m) < 128 * 128 && ServerPlayNetworking.canSend(pl, ShotPayload.TYPE)) ServerPlayNetworking.send(pl, shot);
			sound(level, m, bomb ? Dragons.VORGRATH_BOMB : SoundEvents.BLAZE_SHOOT, 0.8F, bomb ? 1.5F : 1.2F);
			p(level, Dragons.FIRE_BLAST, m, 4, 0.15, 0.08);
		}
	}

	/** Something it spat, flown on the server for the hits (clients fly the fireball themselves). */
	static final class Shot {
		Vec3 pos, vel;
		final double gravity;
		final int life, what, rank;
		int age;

		Shot(Vec3 pos, Vec3 vel, double gravity, int life, int what, int rank) {
			this.pos = pos;
			this.vel = vel;
			this.gravity = gravity;
			this.life = life;
			this.what = what;
			this.rank = rank;
		}
	}

	static void tickShots(DragonPet pet, ServerLevel level) {
		for (Iterator<Shot> it = pet.shots.iterator(); it.hasNext(); ) {
			Shot s = it.next();
			s.vel = s.vel.add(0, -s.gravity, 0);
			Vec3 next = s.pos.add(s.vel);
			Vec3 burst = null;
			var hit = level.clip(new ClipContext(s.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, pet));
			if (hit.getType() != HitResult.Type.MISS) burst = hit.getLocation();
			if (burst == null) {
				for (LivingEntity e : enemies(pet, level, s.pos.add(s.vel.scale(0.5)), s.vel.length() + 3.0))
					if (e.getBoundingBox().inflate(0.4).clip(s.pos, next).isPresent()) {
						burst = mid(e);
						break;
					}
			}
			if (s.what == Spit.SHARDS) {
				Vec3 a = s.pos;
				for (int i = 0; i < 2; i++) shoot(level, Dragons.ICE_SHARD, a.add(s.vel.scale(i * 0.5)), s.vel.scale(0.15));
				if (s.age % 2 == 0) shoot(level, Dragons.FROST_GLINT, a, Vec3.ZERO);
			}
			if (burst == null && ++s.age > s.life) burst = s.pos;
			if (burst == null) {
				s.pos = next;
				continue;
			}
			it.remove();
			burst(pet, level, s, burst);
		}
	}

	private static void burst(DragonPet pet, ServerLevel level, Shot s, Vec3 c) {
		var rnd = level.getRandom();
		switch (s.what) {
			case Spit.FIREBALL -> {
				for (LivingEntity e : enemies(pet, level, c, 2.5)) {
					pet.hit(level, e, dmg(pet, 0.9 + 0.3 * s.rank));
					burn(e, 4);
				}
				radial(level, Dragons.FIRE_BLAST, c, 8, 0.25, 0.08);
				p(level, Dragons.EMBER, c, 8, 0.4, 0.1);
				DragonFireBlock.igniteDisc(level, c, 1.0, 50, rnd);
				sound(level, c, SoundEvents.GENERIC_EXPLODE.value(), 0.5F, 1.6F);
			}
			case Spit.BOMB -> {
				for (LivingEntity e : enemies(pet, level, c, 3.5)) {
					pet.hit(level, e, dmg(pet, 1.3 + 0.3 * s.rank));
					burn(e, 5);
					push(e, c, 0.4, 0.3);
				}
				column(level, c, 2.5);
				radial(level, Dragons.FIRE_BLAST, c, 10, 0.3, 0.12);
				p(level, Dragons.MAGMA_CHUNK, c, 8, 0.3, 0.25);
				DragonFireBlock.igniteDisc(level, c, 1.8, 70, rnd);
				sound(level, c, Dragons.VORGRATH_IMPACT, 0.8F, 1.6F);
			}
			default -> {
				for (LivingEntity e : enemies(pet, level, c, 1.4)) {
					pet.hit(level, e, dmg(pet, 0.5 + 0.2 * s.rank));
					chill(e, 60, 50, s.rank >= 3 ? 1 : 0);
				}
				p(level, Dragons.ICE_SHARD, c, 8, 0.2, 0.15);
				p(level, Dragons.FROST_MIST, c, 1, 0.2, 0.01);
				sound(level, c, SoundEvents.GLASS_BREAK, 0.5F, 1.4F);
			}
		}
	}

	/** Mythrax's dash: a crackling blink through the target to just past it. */
	static final class ThunderStep extends Running {
		ThunderStep(DragonPet pet, LivingEntity t, int r) {
			super(pet, t, r, 14);
			pet.animate(DragonPet.ACT_DASH);
		}

		@Override
		void step(ServerLevel level, int t) {
			if (t < 4) {
				p(level, Dragons.SPARK, pet.position().add(0, pet.getBbHeight() * 0.5, 0), 3, 0.3, 0.1);
				return;
			}
			if (t != 4) return;
			Vec3 from = pet.position();
			Vec3 d = target.position().subtract(from);
			Vec3 flat = new Vec3(d.x, 0, d.z);
			double dist = Math.min(12.0, flat.length() + 2.5);
			if (flat.lengthSqr() < 1.0E-4) return;
			Vec3 dir = flat.normalize();
			Vec3 to = from.add(dir.scale(dist)).add(0, d.y, 0);
			var hit = level.clip(new ClipContext(from.add(0, 0.5, 0), to.add(0, 0.5, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, pet));
			if (hit.getType() != HitResult.Type.MISS) to = hit.getLocation().subtract(dir.scale(0.8)).subtract(0, 0.5, 0);
			Vec3 seg = to.subtract(from);
			double segLen = seg.length();
			Set<LivingEntity> done = new HashSet<>();
			for (LivingEntity e : enemies(pet, level, from.add(seg.scale(0.5)), segLen / 2 + 2.0)) {
				Vec3 c = e.position();
				double k = segLen < 1.0E-3 ? 0 : Mth.clamp(c.subtract(from).dot(seg) / (segLen * segLen), 0.0, 1.0);
				if (c.distanceTo(from.add(seg.scale(k))) < 1.5 + e.getBbWidth() / 2 && done.add(e)) pet.hit(level, e, dmg(pet, 1.2 + 0.3 * rank));
			}
			bolt(level, from.add(0, 0.8, 0), to.add(0, 0.8, 0), 0.18F, 6, BoltPayload.ARC);
			p(level, Dragons.ARC_GLOW, from.add(0, 0.8, 0), 1, 0.0, 0.0);
			pet.teleportTo(to.x, to.y, to.z);
			pet.getNavigation().stop();
			p(level, Dragons.SPARK, to.add(0, 0.6, 0), 12, 0.4, 0.25);
			sound(level, to, Dragons.MYTHRAX_DASH, 0.7F, 1.5F);
		}
	}

	/** The drake's ultimate: gathers fire, then bursts in a ring of flame. */
	static final class Inferno extends Running {
		Inferno(DragonPet pet, LivingEntity t) {
			super(pet, t, 1, 40);
			pet.animate(DragonPet.ACT_NOVA);
		}

		@Override
		void step(ServerLevel level, int t) {
			Vec3 c = pet.position().add(0, pet.getBbHeight() * 0.5, 0);
			if (t == 0) sound(level, c, Dragons.VORGRATH_BREATH_CHARGE, 0.8F, 1.3F);
			if (t < 16) {
				for (int i = 0; i < 3; i++) {
					double a = level.getRandom().nextDouble() * Mth.TWO_PI;
					Vec3 o = c.add(Math.cos(a) * 3, level.getRandom().nextDouble() * 2 - 0.5, Math.sin(a) * 3);
					shoot(level, Dragons.FLAME, o, c.subtract(o).scale(0.15));
				}
				return;
			}
			if (t != 16) return;
			for (LivingEntity e : enemies(pet, level, c, 6.0)) {
				pet.hit(level, e, dmg(pet, 2.0));
				burn(e, 6);
				push(e, c, 0.8, 0.4);
			}
			column(level, pet.position(), 4.0);
			radial(level, Dragons.FIRE_BLAST, c, 24, 0.5, 0.05);
			radial(level, Dragons.FLAME, pet.position().add(0, 0.2, 0), 16, 0.35, 0.0);
			DragonFireBlock.igniteDisc(level, pet.position(), 3.5, 80, level.getRandom());
			sound(level, c, Dragons.VORGRATH_IMPACT, 1.0F, 1.3F);
			pet.playSound(PetSounds.roar(pet.kind), 1.2F, 1.0F);
		}
	}

	/** Young Vorgrath's ultimate: slams down and sends six lines of fire pillars racing out. */
	static final class Eruption extends Running {
		private final Set<LivingEntity> hit = new HashSet<>();
		private final double[] angles = new double[6];

		Eruption(DragonPet pet, LivingEntity t) {
			super(pet, t, 1, 44);
			pet.animate(DragonPet.ACT_SLAM);
			double a0 = Math.atan2(t.getZ() - pet.getZ(), t.getX() - pet.getX());
			for (int i = 0; i < 6; i++) angles[i] = a0 + i * Mth.TWO_PI / 6;
		}

		@Override
		void step(ServerLevel level, int t) {
			Vec3 base = pet.position();
			if (t == 2) sound(level, base, Dragons.VORGRATH_BREATH_CHARGE, 0.7F, 1.4F);
			if (t == 10) {
				sound(level, base, Dragons.VORGRATH_ERUPT, 0.8F, 1.5F);
				radial(level, Dragons.FIRE_BLAST, base.add(0, 0.3, 0), 12, 0.35, 0.05);
			}
			if (t < 10 || (t - 10) % 2 != 0) return;
			int step = (t - 10) / 2 + 1;
			double r = step * 1.5;
			if (r > 10.0) return;
			for (double a : angles) {
				Vec3 at = base.add(Math.cos(a) * r, 0, Math.sin(a) * r);
				column(level, at, 2.5);
				for (LivingEntity e : enemies(pet, level, at.add(0, 0.8, 0), 1.6))
					if (hit.add(e)) {
						pet.hit(level, e, dmg(pet, 1.8));
						burn(e, 5);
						push(e, at, 0.2, 0.6);
					}
			}
			if (step % 2 == 1) sound(level, base.add(Math.cos(angles[0]) * r, 0, Math.sin(angles[0]) * r), Dragons.VORGRATH_IGNITE, 0.6F, 1.4F);
		}
	}

	/** Young Glacius' ultimate: a burst of frost that freezes everything round it. */
	static final class FrostNova extends Running {
		FrostNova(DragonPet pet, LivingEntity t) {
			super(pet, t, 1, 36);
			pet.animate(DragonPet.ACT_NOVA);
		}

		@Override
		void step(ServerLevel level, int t) {
			Vec3 c = pet.position().add(0, pet.getBbHeight() * 0.5, 0);
			if (t == 0) sound(level, c, Dragons.GLACIUS_NOVA_CHARGE, 0.8F, 1.4F);
			if (t < 14) {
				for (int i = 0; i < 3; i++) {
					double a = level.getRandom().nextDouble() * Mth.TWO_PI;
					Vec3 o = c.add(Math.cos(a) * 3, level.getRandom().nextDouble() * 2 - 0.5, Math.sin(a) * 3);
					shoot(level, Dragons.FROST_GLINT, o, c.subtract(o).scale(0.15));
				}
				return;
			}
			if (t != 14) return;
			for (LivingEntity e : enemies(pet, level, c, 6.0)) {
				pet.hit(level, e, dmg(pet, 1.8));
				chill(e, 140, 80, 3);
				push(e, c, 0.5, 0.2);
			}
			radial(level, Dragons.FROST_BLAST, c, 24, 0.5, 0.05);
			radial(level, Dragons.ICE_SHARD, c, 16, 0.6, 0.15);
			p(level, Dragons.FROST_MIST, pet.position().add(0, 0.2, 0), 6, 2.5, 0.01);
			sound(level, c, Dragons.GLACIUS_NOVA, 1.0F, 1.4F);
			pet.playSound(PetSounds.roar(pet.kind), 1.2F, 1.0F);
		}
	}

	/** Young Mythrax's ultimate: roars at the sky and calls bolts down on marked spots round its enemies. */
	static final class StormCall extends Running {
		private final List<Vec3> spots = new ArrayList<>();

		StormCall(DragonPet pet, LivingEntity t) {
			super(pet, t, 1, 46);
			pet.animate(DragonPet.ACT_ROAR);
		}

		@Override
		void step(ServerLevel level, int t) {
			var rnd = level.getRandom();
			if (t == 4) {
				pet.playSound(PetSounds.roar(pet.kind), 1.2F, 1.0F);
				List<LivingEntity> foes = enemies(pet, level, pet.position(), 14.0);
				for (int i = 0; i < 6; i++) {
					Vec3 at;
					if (!foes.isEmpty() && i < 4) at = foes.get(i % foes.size()).position();
					else at = target.position().add(rnd.nextGaussian() * 3, 0, rnd.nextGaussian() * 3);
					spots.add(at);
				}
			}
			if (t >= 4 && t < 22 && t % 3 == 1)
				for (Vec3 s : spots) level.sendParticles(t >= 17 ? Dragons.STORM_MARK_LOCKED : Dragons.STORM_MARK, s.x, s.y + 0.05, s.z, 1, 0, 0, 0, 0);
			if (t != 22) return;
			for (Vec3 s : spots) {
				bolt(level, s.add(rnd.nextGaussian() * 2, 32, rnd.nextGaussian() * 2), s, 0.22F, 8, BoltPayload.STRIKE);
				p(level, Dragons.SPARK, s.add(0, 0.3, 0), 10, 0.5, 0.3);
				for (LivingEntity e : enemies(pet, level, s.add(0, 0.8, 0), 2.2)) pet.hit(level, e, dmg(pet, 2.0));
			}
			sound(level, target.position(), Dragons.MYTHRAX_STRIKE, 1.0F, 1.3F);
		}
	}

	/** Sends a void effect to the players near it ({@code client.VoidFx} plays it). */
	static final class VoidFxSend {
		static void send(ServerLevel level, VoidPayload pl) {
			Vec3 at = new Vec3(pl.x(), pl.y(), pl.z());
			for (ServerPlayer p : level.players())
				if (p.distanceToSqr(at) < 128 * 128 && ServerPlayNetworking.canSend(p, VoidPayload.TYPE)) ServerPlayNetworking.send(p, pl);
		}
	}

	/** The young Ender Dragon's step: it sinks into a rift and comes out of another just behind the target, biting. */
	static final class RiftStep extends Running {
		RiftStep(DragonPet pet, LivingEntity t, int r) {
			super(pet, t, r, 16);
			pet.animate(DragonPet.ACT_DASH);
		}

		@Override
		void step(ServerLevel level, int t) {
			Vec3 at = pet.position();
			if (t == 0) {
				VoidFxSend.send(level, new VoidPayload(VoidPayload.RIFT, at.x, at.y, at.z, pet.getBbHeight() * 1.6F, pet.getYRot(), 0.0F, 14, level.getRandom().nextInt()));
				sound(level, at, Dragons.ENDER_RIFT, 0.6F, 1.6F);
			}
			if (t < 5) {
				p(level, Dragons.VOID_PUFF, at.add(0, pet.getBbHeight() * 0.5, 0), 1, 0.3, 0.01);
				p(level, ParticleTypes.REVERSE_PORTAL, at.add(0, pet.getBbHeight() * 0.5, 0), 4, 0.3, 0.1);
				return;
			}
			if (t != 5) return;
			Vec3 c = target.position();
			Vec3 d = c.subtract(at);
			Vec3 dir = new Vec3(d.x, 0, d.z);
			if (dir.lengthSqr() < 1.0E-4) return;
			dir = dir.normalize();
			Vec3 to = c.add(dir.scale(1.6 + target.getBbWidth() / 2));
			if (!level.noCollision(pet, pet.getDimensions(pet.getPose()).makeBoundingBox(to))) to = c.subtract(dir.scale(1.6 + target.getBbWidth() / 2));
			if (!level.noCollision(pet, pet.getDimensions(pet.getPose()).makeBoundingBox(to))) return;
			p(level, ParticleTypes.REVERSE_PORTAL, at.add(0, 0.6, 0), 20, 0.4, 0.3);
			pet.teleportTo(to.x, to.y, to.z);
			pet.getNavigation().stop();
			pet.flight().face(c);
			VoidFxSend.send(level, new VoidPayload(VoidPayload.RIFT, to.x, to.y, to.z, pet.getBbHeight() * 1.6F, pet.getYRot() + 180.0F, 0.0F, 12, level.getRandom().nextInt()));
			pet.hit(level, target, dmg(pet, 1.2 + 0.3 * rank));
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, rank >= 3 ? 1 : 0));
			p(level, Dragons.VOID_STAR, mid(target), 10, 0.4, 0.15);
			p(level, ParticleTypes.REVERSE_PORTAL, to.add(0, 0.6, 0), 20, 0.4, 0.3);
			sound(level, to, Dragons.ENDER_RIFT, 0.7F, 1.4F);
			sound(level, to, Dragons.ENDER_BITE, 0.7F, 1.5F);
		}
	}

	/**
	 * The young Ender Dragon's ultimate: a small black hole opens among its enemies, drags them in for 2 s (players are
	 * never pulled: its pull is done here, on mobs only), then collapses.
	 */
	static final class Singularity extends Running {
		private static final int OPEN = 8, COLLAPSE = 48;
		private Vec3 at;

		Singularity(DragonPet pet, LivingEntity t) {
			super(pet, t, 1, 54);
			pet.animate(DragonPet.ACT_NOVA);
		}

		@Override
		void step(ServerLevel level, int t) {
			if (t == 2) pet.playSound(PetSounds.roar(pet.kind), 1.2F, 1.0F);
			if (t == OPEN) {
				at = target.position().add(0, Math.min(1.5, target.getBbHeight() * 0.6), 0);
				VoidFxSend.send(level, new VoidPayload(VoidPayload.HOLE, at.x, at.y, at.z, 1.2F, 0.0F, 0.0F, COLLAPSE - OPEN, level.getRandom().nextInt()));
				sound(level, at, Dragons.ENDER_SINGULARITY, 0.9F, 1.4F);
			}
			if (at == null || t < OPEN) return;
			if (t < COLLAPSE) {
				for (LivingEntity e : enemies(pet, level, at, 8.0)) {
					Vec3 d = at.subtract(mid(e));
					double l = d.length();
					if (l < 0.6) continue;
					e.setDeltaMovement(e.getDeltaMovement().scale(0.8).add(d.scale(0.11 / l)));
					e.hurtMarked = true;
					if (t % 10 == 0 && l < 2.2) pet.hit(level, e, dmg(pet, 0.35));
				}
				if (t % 3 == 0) p(level, ParticleTypes.REVERSE_PORTAL, at, 6, 1.2, 0.05);
				return;
			}
			if (t != COLLAPSE) return;
			for (LivingEntity e : enemies(pet, level, at, 4.5)) {
				pet.hit(level, e, dmg(pet, 2.0));
				push(e, at, 0.8, 0.4);
			}
			VoidFxSend.send(level, new VoidPayload(VoidPayload.NOVA, at.x, at.y, at.z, 6.0F, 0, 0, 14, level.getRandom().nextInt()));
			radial(level, Dragons.VOID_STAR, at, 20, 0.5, 0.1);
			radial(level, Dragons.VOID_PUFF, at, 12, 0.3, 0.02);
			sound(level, at, Dragons.ENDER_COLLAPSE, 1.0F, 1.4F);
		}
	}
}
