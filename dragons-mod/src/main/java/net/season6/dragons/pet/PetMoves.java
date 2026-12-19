package net.season6.dragons.pet;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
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

/**
 * What a dragon does with the moves it has learned ({@link PetSkills}): the passive bite and scale effects, and the
 * active moves, each a short timed sequence ({@link Running}) the dragon plays instead of biting, with its own
 * cooldown and a short gap after every move. Effects reuse the bosses' particles, fireballs ({@link ShotPayload}) and
 * lightning ({@link BoltPayload}); all of it only hurts enemies ({@link #isEnemy}): never its owner, the owner's pets or
 * other players (unless a player is its target).
 */
public final class PetMoves {
	/** Ticks between two moves (it bites in between). */
	private static final int GAP = 40;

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
			if (target.isAlive() && t < length) pet.getLookControl().setLookAt(target, 30.0F, 30.0F);
			step(level, t);
			if (++t >= length) pet.running = null;
		}

		abstract void step(ServerLevel level, int t);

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
			if (pet.isOrderedToSit() || pet.running != null || pet.tickCount < pet.movesReadyAt) return false;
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
			"ice_shards", "thunder_step", "inferno", "eruption", "frost_nova", "storm_call");

	/** Plays a move now (at its learned rank, at least 1), whatever its cooldown: for testing. */
	static boolean force(DragonPet pet, String id, LivingEntity t) {
		Running m = start(pet, id, Math.max(1, pet.rank(id)), t);
		if (m == null) return false;
		pet.running = m;
		return true;
	}

	/** Which move to play now against t, or null. Ultimates first (when they're worth it), then a random ready one. */
	static Running pick(DragonPet pet, ServerLevel level, LivingEntity t) {
		double d = pet.distanceTo(t);
		int around = enemies(pet, level, pet.position(), 7.0).size();
		boolean big = around >= 2 || t.getMaxHealth() >= 40.0F;
		String[] ultimates = { "inferno", "eruption", "frost_nova", "storm_call" };
		for (String u : ultimates) {
			int r = pet.rank(u);
			if (r > 0 && pet.ready(u) && big && d < (u.equals("storm_call") ? 14.0 : 6.0)) return start(pet, u, r, t);
		}
		List<String> ok = new ArrayList<>();
		if (pet.rank("tail_sweep") > 0 && pet.ready("tail_sweep") && d < 4.0) ok.add("tail_sweep");
		if (pet.rank("dive") > 0 && pet.ready("dive") && d > 3.0 && d < 16.0) ok.add("dive");
		for (String b : new String[] { "fire_breath", "frost_breath" })
			if (pet.rank(b) > 0 && pet.ready(b) && d > 1.5 && d < 5.0 + pet.rank(b)) ok.add(b);
		if (pet.rank("lightning_breath") > 0 && pet.ready("lightning_breath") && d > 1.5 && d < 8.0 + 2 * pet.rank("lightning_breath"))
			ok.add("lightning_breath");
		for (String s : new String[] { "fireball", "magma_bomb", "ice_shards" })
			if (pet.rank(s) > 0 && pet.ready(s) && d > 3.0 && d < 24.0) ok.add(s);
		if (pet.rank("thunder_step") > 0 && pet.ready("thunder_step") && d > 3.0 && d < 12.0) ok.add("thunder_step");
		if (ok.isEmpty()) return null;
		String id = ok.get(level.getRandom().nextInt(ok.size()));
		return start(pet, id, pet.rank(id), t);
	}

	private static Running start(DragonPet pet, String id, int r, LivingEntity t) {
		Running m = switch (id) {
			case "tail_sweep" -> new TailSweep(pet, t, r);
			case "dive" -> new Dive(pet, t, r);
			case "fire_breath" -> new Breath(pet, t, r, false);
			case "frost_breath" -> new Breath(pet, t, r, true);
			case "lightning_breath" -> new Beam(pet, t, r);
			case "fireball" -> new Spit(pet, t, r, Spit.FIREBALL);
			case "magma_bomb" -> new Spit(pet, t, r, Spit.BOMB);
			case "ice_shards" -> new Spit(pet, t, r, Spit.SHARDS);
			case "thunder_step" -> new ThunderStep(pet, t, r);
			case "inferno" -> new Inferno(pet, t);
			case "eruption" -> new Eruption(pet, t);
			case "frost_nova" -> new FrostNova(pet, t);
			case "storm_call" -> new StormCall(pet, t);
			default -> null;
		};
		if (m == null) return null;
		pet.cooldown(id, cooldown(id));
		return m;
	}

	private static int cooldown(String id) {
		return switch (id) {
			case "tail_sweep" -> 160;
			case "dive" -> 280;
			case "fire_breath", "frost_breath" -> 240;
			case "lightning_breath" -> 220;
			case "fireball", "ice_shards" -> 140;
			case "magma_bomb" -> 160;
			case "thunder_step" -> 180;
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
				Vec3 up = at.add(0, 6, 0).subtract(pet.position());
				pet.setDeltaMovement(up.normalize().scale(Math.min(0.7, up.length() / 4.0)));
				if (t == 2) sound(level, pet.position(), Dragons.GLACIUS_WINGS, 0.8F, 1.6F);
				return;
			}
			if (!landed && t < 26) {
				Vec3 d = at.add(0, 0.5, 0).subtract(pet.position());
				pet.setDeltaMovement(d.normalize().scale(1.25));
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

	/** A cone of fire (or frost) from its mouth, swept a little across the target. */
	static final class Breath extends Running {
		private final boolean frost;

		Breath(DragonPet pet, LivingEntity t, int r, boolean frost) {
			super(pet, t, r, 34);
			this.frost = frost;
			pet.animate(DragonPet.ACT_BREATH);
		}

		@Override
		void step(ServerLevel level, int t) {
			Vec3 m = mouth(pet);
			if (t == 2) sound(level, m, frost ? Dragons.GLACIUS_BREATH_CHARGE : Dragons.VORGRATH_BREATH_CHARGE, 0.6F, 1.6F);
			if (t < 8) {
				p(level, frost ? Dragons.FROST_GLINT : Dragons.EMBER, m, 2, 0.15, 0.02);
				return;
			}
			if (t > 30) return;
			if (t == 8) sound(level, m, frost ? Dragons.GLACIUS_BREATH : Dragons.VORGRATH_BREATH, 0.8F, 1.5F);
			double len = 5.0 + rank;
			// a slow sweep of ±12° across the aim
			Vec3 to = aim().subtract(m).normalize();
			double sway = Math.sin((t - 8) * 0.3) * Math.toRadians(12);
			Vec3 dir = new Vec3(to.x * Math.cos(sway) - to.z * Math.sin(sway), to.y, to.x * Math.sin(sway) + to.z * Math.cos(sway)).normalize();
			var rnd = level.getRandom();
			for (int i = 0; i < 4; i++) {
				Vec3 v = dir.add(rnd.nextGaussian() * 0.08, rnd.nextGaussian() * 0.08, rnd.nextGaussian() * 0.08).normalize().scale(0.55 + rnd.nextDouble() * 0.25);
				shoot(level, frost ? Dragons.FROST_BLAST : Dragons.FIRE_BLAST, m, v);
			}
			if (t % 2 == 0) shoot(level, frost ? Dragons.ICE_SHARD : Dragons.EMBER, m, dir.scale(0.7));
			if (t % 4 != 0) return;
			double cos = Math.cos(Math.toRadians(25));
			for (LivingEntity e : enemies(pet, level, m, len + 1.0)) {
				Vec3 to2 = mid(e).subtract(m);
				double dist = to2.length();
				if (dist > len + 0.5 || dist > 0.5 && to2.normalize().dot(dir) < cos) continue;
				pet.hit(level, e, dmg(pet, 0.3 + 0.1 * rank));
				if (frost) chill(e, 50, 50, rank >= 3 ? 1 : 0);
				else burn(e, 3 + rank);
			}
			// where it lands
			Vec3 end = m.add(dir.scale(len));
			var hit = level.clip(new ClipContext(m, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, pet));
			Vec3 land = hit.getType() == HitResult.Type.MISS ? end : hit.getLocation();
			if (frost) p(level, Dragons.FROST_MIST, land, 2, 0.6, 0.01);
			else if (t % 8 == 0) DragonFireBlock.igniteDisc(level, land, 0.9, 50, rnd);
		}
	}

	/** Mythrax's line: a crackling beam from its mouth, short sparks of lightning along it. */
	static final class Beam extends Running {
		Beam(DragonPet pet, LivingEntity t, int r) {
			super(pet, t, r, 30);
			pet.animate(DragonPet.ACT_BREATH);
		}

		@Override
		void step(ServerLevel level, int t) {
			Vec3 m = mouth(pet);
			if (t == 0) sound(level, m, Dragons.MYTHRAX_CHARGE, 0.5F, 1.6F);
			if (t < 8) {
				p(level, Dragons.SPARK, m, 3, 0.15, 0.1);
				return;
			}
			if (t > 26) return;
			if (t == 8) sound(level, m, Dragons.MYTHRAX_BLAST, 0.6F, 1.5F);
			if (t % 3 != 2) return;
			double len = 8.0 + 2 * rank;
			Vec3 dir = aim().subtract(m).normalize();
			Vec3 end = m.add(dir.scale(len));
			var hit = level.clip(new ClipContext(m, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, pet));
			if (hit.getType() != HitResult.Type.MISS) end = hit.getLocation();
			bolt(level, m, end, 0.1F, 4, BoltPayload.ARC);
			p(level, Dragons.SPARK, end, 6, 0.3, 0.2);
			if (t % 6 == 2) sound(level, end, Dragons.MYTHRAX_ZAP, 0.4F, 1.6F);
			Vec3 seg = end.subtract(m);
			double segLen = seg.length();
			for (LivingEntity e : enemies(pet, level, m.add(seg.scale(0.5)), segLen / 2 + 1.5)) {
				Vec3 c = mid(e);
				double k = Mth.clamp(c.subtract(m).dot(seg) / (segLen * segLen), 0.0, 1.0);
				if (c.distanceTo(m.add(seg.scale(k))) < 1.3 + e.getBbWidth() / 2) pet.hit(level, e, dmg(pet, 0.35 + 0.1 * rank));
			}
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
}
