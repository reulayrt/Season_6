package net.season6.dragons.pet;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * How a flying dragon moves: like a bird, not like vanilla's flying mobs. Vanilla's flying move control pushes full
 * speed up or full speed down by which side of its target height the mob is on (air barely slows rising and falling),
 * so a parrot-style flyer bobs up and down round its height like a bungee jumper, and it snaps its heading up to 90° a
 * tick. Here the dragon keeps its momentum: its speed changes gently, it turns along an arc (tighter when slow, wide
 * when fast, so a dragon that overshoots swings round and comes back), it climbs and sinks smoothly to its height
 * without overshooting, keeps clear of the ground (looking ahead along its path), goes over or round what stands in
 * its way (a wall, a tree, a pillar) and, when shoved, slides off and recovers instead of spinning round.
 * <p>
 * Whoever steers it gives it an order every tick: a velocity to fly at ({@link #velocity}), a spot to reach
 * ({@link #toward}; vanilla's flying path navigation does that through {@link #setWantedPosition}), or, for plunges, an
 * exact velocity ({@link #drive}). An order lasts {@value #HOLD} ticks; with none it glides on, slowing to a hover, and
 * holds its height. The server ticks this; clients draw what the server moves (see {@code DragonPet#clientFlight}).
 */
public final class PetFlight extends MoveControl<DragonPet> {
	/** Blocks a tick per tick: speeding up, slowing down. */
	static final double ACCEL = 0.03, BRAKE = 0.04;
	/** Sideways acceleration it can turn with (blocks a tick per tick): the turn radius is speed² / this. */
	static final double LATERAL = 0.055;
	/** Fastest turn (while slow or hovering), radians a tick. */
	static final double MAX_TURN = Math.toRadians(22.0);
	/** Climb and sink rates (blocks a tick), how fast those change, and the braking it plans with near its height. */
	static final double CLIMB = 0.3, SINK = 0.38, V_ACCEL = 0.02, V_PLAN = 0.016;
	/** How far over the ground it keeps (feet), unless it is landing. */
	static final double CLEARANCE = 1.8;
	/** Ticks an order lasts without being given again. */
	static final int HOLD = 3;

	private static final int NONE = 0, VELOCITY = 1, SPOT = 2, DRIVE = 3;
	/** Blocks it looks ahead for obstacles (at a hover / the most), how high a climb may take it over one, turning steps. */
	static final double LOOK_MIN = 2.0, LOOK_MAX = 8.0, HOP = 2.0, DODGE_STEP = Math.toRadians(25.0);
	/** Ticks it keeps going round on the side it picked. */
	static final int DODGE_HOLD = 20;

	private int kind = NONE, orderAt = -100, faceAt = -100, dodgeSide = 1, dodgeUntil = -100;
	private Vec3 want = Vec3.ZERO, spot = Vec3.ZERO, drift = Vec3.ZERO, face;
	private double pace, minAir, agility = 1.0;
	private boolean brake, landing;

	PetFlight(DragonPet pet) {
		super(pet);
	}

	// ---- orders ------------------------------------------------------------------------------------------------

	/** Fly at this velocity (blocks a tick), never slower than minAir horizontally (so it turns in a glide, not on the spot). */
	public void velocity(Vec3 v, double minAir) {
		order(VELOCITY);
		this.want = v;
		this.minAir = minAir;
	}

	/** Fly to a spot at up to pace (blocks a tick); braking: it slows to stop there, else it flies through it. */
	public void toward(Vec3 spot, double pace, boolean brake) {
		toward(spot, pace, brake, Vec3.ZERO, false);
	}

	/** The same, matching drift (a moving spot's velocity); landing: down to the ground, no clearance kept. */
	public void toward(Vec3 spot, double pace, boolean brake, Vec3 drift, boolean landing) {
		order(SPOT);
		this.spot = spot;
		this.pace = pace;
		this.brake = brake;
		this.drift = drift;
		this.landing = landing;
	}

	/** Exactly this velocity (plunges, dives, the end of a move): no momentum, it only turns its body to match. */
	public void drive(Vec3 v) {
		order(DRIVE);
		this.want = v;
	}

	/** While it's slow (hovering), it turns to face this point. */
	public void face(Vec3 at) {
		face = at;
		faceAt = mob.tickCount;
	}

	/** This order turns and changes speed k times as hard (moves that need to be quick about it). */
	public void agile(double k) {
		agility = k;
	}

	private void order(int k) {
		kind = k;
		orderAt = mob.tickCount;
		agility = 1.0;
		minAir = 0.0;
		operation = Operation.MOVE_TO;
	}

	/** Vanilla's path navigation (and anything else using a move control): a spot, braking only at its path's end. */
	@Override
	public void setWantedPosition(double x, double y, double z, double speed) {
		super.setWantedPosition(x, y, z, speed);
		Path path = mob.getNavigation().getPath();
		boolean last = path == null || path.isDone() || path.getNextNodeIndex() >= path.getNodeCount() - 1;
		toward(new Vec3(x, y, z), cruise(speed), last);
	}

	/** Its top speed for a speed modifier, blocks a tick (its flying pace at the follow goal's hurry, scaled linearly). */
	public double cruise(double modifier) {
		return DragonPet.airPace(mob.getAttributeValue(Attributes.FLYING_SPEED)) / 20.0 * modifier / DragonPet.FollowGoal.HURRY;
	}

	/** Vertical speed to close dy without overshooting (it plans to brake at {@link #V_PLAN}, below what it can). */
	public static double arriveY(double dy) {
		double a = Math.abs(dy), max = dy > 0 ? CLIMB : SINK;
		return Math.signum(dy) * Math.min(max, Math.min(Math.sqrt(2.0 * V_PLAN * a), 0.12 * a));
	}

	// ---- ticking -----------------------------------------------------------------------------------------------

	@Override
	public void tick() {
		DragonPet p = mob;
		p.setSpeed(0.0F);
		p.setZza(0.0F);
		p.setXxa(0.0F);
		p.setYya(0.0F);
		Vec3 v = p.getDeltaMovement();
		boolean live = kind != NONE && p.tickCount - orderAt <= HOLD;
		if (!live) operation = Operation.WAIT;
		if (live && kind == DRIVE) {
			p.setDeltaMovement(want);
			turnBody(want, Math.toRadians(30.0));
			return;
		}
		double top = cruise(DragonPet.FollowGoal.HURRY) * 1.05;
		Vec3 w;
		double air = 0.0;
		boolean land = p.descending;
		if (!live) {
			// nobody steering: it glides on, slowing to a hover, and holds its height; landing (or told to sit) it sinks to
			// the ground under control, also from higher than it can see the ground
			w = new Vec3(v.x * 0.9, 0.0, v.z * 0.9);
			agility = 1.0;
			if (land || p.isOrderedToSit()) {
				double ground = groundTop(p.position(), 0.0);
				w = new Vec3(w.x, ground > Double.NEGATIVE_INFINITY ? arriveY(ground - p.getY()) - 0.04 : -0.25, w.z);
				land = true;
			}
		} else if (kind == VELOCITY) {
			w = want;
			air = minAir;
		} else {
			Vec3 d = spot.subtract(p.position());
			double dh = Math.sqrt(d.x * d.x + d.z * d.z);
			double sp = brake ? Math.min(pace, Math.min(Math.sqrt(2.0 * 0.03 * dh), 0.15 * dh)) : pace;
			w = dh > 1.0E-4 ? new Vec3(d.x / dh * sp, arriveY(d.y), d.z / dh * sp) : new Vec3(0.0, arriveY(d.y), 0.0);
			w = w.add(drift);
			top = Math.max(top, pace);
			land |= landing;
		}
		if (land) {
			double ground = groundTop(p.position(), 0.0);
			if (ground > Double.NEGATIVE_INFINITY && p.descending) w = new Vec3(w.x, Math.min(w.y, arriveY(ground - p.getY()) - 0.04), w.z);
		} else w = keepClear(w);
		w = avoid(w, v, land);
		steer(v, w, top, air);
	}

	/** Raises the wanted climb where the ground (under it, and ahead along where it's going) comes within {@link #CLEARANCE}. */
	private Vec3 keepClear(Vec3 w) {
		Vec3 pos = mob.position();
		double h = Math.sqrt(w.x * w.x + w.z * w.z);
		double floor = groundTop(pos, 1.0);
		if (h > 0.05) {
			double look = Math.min(5.0, h * 12.0);
			floor = Math.max(floor, groundTop(pos.add(w.x / h * look, 0.0, w.z / h * look), 2.0));
		}
		if (floor == Double.NEGATIVE_INFINITY) return w;
		double min = floor + CLEARANCE;
		if (pos.y >= min + 0.3) return w;
		return new Vec3(w.x, Math.max(w.y, arriveY(min - pos.y) + (pos.y < min ? 0.02 : 0.0)), w.z);
	}

	/**
	 * Steers round what's in its way along where it wants to go (further ahead the faster it flies): over it if a short
	 * climb clears it (not while landing), else round it, turning a little further each step until the way is clear and
	 * keeping to the side it picked while it's in the way (so it doesn't dither between left and right).
	 */
	private Vec3 avoid(Vec3 w, Vec3 v, boolean land) {
		double h = Math.sqrt(w.x * w.x + w.z * w.z);
		if (h < 0.03) return w;
		double dx = w.x / h, dz = w.z / h;
		double look = Mth.clamp(1.5 + Math.sqrt(v.x * v.x + v.z * v.z) * 14.0, LOOK_MIN, LOOK_MAX);
		AABB box = mob.getBoundingBox().inflate(0.15, 0.0, 0.15);
		if (clear(box, dx, dz, look)) return w;
		if (!land) {
			AABB up = box.move(0.0, HOP, 0.0);
			if (mob.level().noCollision(mob, up) && clear(up, dx, dz, look)) return new Vec3(w.x, Math.max(w.y, CLIMB), w.z);
		}
		double base = Math.atan2(dz, dx);
		int first = dodgeSide;
		if (mob.tickCount > dodgeUntil) {
			// round the side it's already leaning toward
			double d = v.x * v.x + v.z * v.z > 1.0E-4 ? Mth.wrapDegrees((Math.atan2(v.z, v.x) - base) * Mth.RAD_TO_DEG) : 0.0;
			first = d >= 0.0 ? 1 : -1;
		}
		for (int i = 1; i <= 6; i++) {
			for (int k = 0; k < 2; k++) {
				int side = k == 0 ? first : -first;
				double a = base + side * i * DODGE_STEP;
				double ax = Math.cos(a), az = Math.sin(a);
				if (!clear(box, ax, az, Math.max(LOOK_MIN, look * (1.0 - 0.1 * i)))) continue;
				dodgeSide = side;
				dodgeUntil = mob.tickCount + DODGE_HOLD;
				double sp = h * (1.0 - 0.07 * i);
				return new Vec3(ax * sp, w.y, az * sp);
			}
		}
		// boxed in: slow down and go up
		return new Vec3(w.x * 0.2, land ? w.y : Math.max(w.y, CLIMB), w.z * 0.2);
	}

	/** No block (or solid entity) in the box's way for dist blocks along (dx, dz). */
	private boolean clear(AABB box, double dx, double dz, double dist) {
		for (double d = 0.5; d <= dist + 1.0E-6; d += 0.5)
			if (!mob.level().noCollision(mob, box.move(dx * d, 0.0, dz * d))) return false;
		return true;
	}

	/** Top of the highest solid block or fluid from up blocks over at down to 8 below its feet (or -inf). */
	double groundTop(Vec3 at, double up) {
		BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
		int x = Mth.floor(at.x), z = Mth.floor(at.z), top = Mth.floor(at.y + up), bottom = Mth.floor(at.y) - 8;
		for (int y = top; y >= bottom; y--) {
			q.set(x, y, z);
			BlockState s = mob.level().getBlockState(q);
			if (!s.getFluidState().isEmpty()) return y + s.getFluidState().getHeight(mob.level(), q);
			var shape = s.getCollisionShape(mob.level(), q);
			if (!shape.isEmpty()) return y + shape.max(net.minecraft.core.Direction.Axis.Y);
		}
		return Double.NEGATIVE_INFINITY;
	}

	/**
	 * Turns the velocity it has toward the one it wants: its forward speed (along the way its body faces) and heading
	 * change within its limits, anything sideways (a shove, a knockback) slides off over a few ticks, its vertical
	 * speed eases toward the wanted climb or sink.
	 */
	private void steer(Vec3 v, Vec3 w, double top, double air) {
		DragonPet p = mob;
		double heading = (p.getYRot() + 90.0F) * Mth.DEG_TO_RAD;
		double fx = Math.cos(heading), fz = Math.sin(heading);
		double sp = v.x * fx + v.z * fz;
		double fwd = Math.max(sp, 0.0);
		double slipX = (v.x - fx * fwd) * 0.75, slipZ = (v.z - fz * fwd) * 0.75;
		double sw = Math.sqrt(w.x * w.x + w.z * w.z);
		double turn;
		double target;
		if (sw > 1.0E-3) {
			double d = Mth.wrapDegrees((Math.atan2(w.z, w.x) - heading) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
			double limit = Math.min(MAX_TURN, LATERAL / Math.max(fwd, 0.05)) * agility;
			turn = Mth.clamp(d, -limit, limit);
			// a sharp turn takes a little speed off (it banks round instead of stopping to turn)
			double sharp = Mth.clamp((Math.abs(d) - Math.PI / 3.0) / (Math.PI * 2.0 / 3.0), 0.0, 1.0);
			target = Math.max(air, Math.min(top, sw) * (1.0 - 0.35 * sharp));
		} else {
			turn = 0.0;
			target = air;
		}
		// hovering with somewhere to look: it turns to face it
		if (fwd < 0.12 && face != null && p.tickCount - faceAt <= HOLD) {
			double want = Math.atan2(face.z - p.getZ(), face.x - p.getX());
			double d = Mth.wrapDegrees((want - heading) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
			double k = 1.0 - fwd / 0.12;
			turn = turn * (1.0 - k) + Mth.clamp(d, -Math.toRadians(14.0), Math.toRadians(14.0)) * k;
		}
		heading += turn;
		fwd += Mth.clamp(target - fwd, -BRAKE * agility, ACCEL * agility);
		double excess = Math.max(0.0, Math.abs(w.y - v.y) - 0.1);
		double va = (V_ACCEL + 0.2 * excess) * agility;
		double vy = v.y + Mth.clamp(w.y - v.y, -va, va);
		p.setDeltaMovement(Math.cos(heading) * fwd + slipX, vy, Math.sin(heading) * fwd + slipZ);
		float yaw = (float) (heading * Mth.RAD_TO_DEG) - 90.0F;
		p.setYRot(Mth.wrapDegrees(yaw));
		p.yBodyRot = p.getYRot();
	}

	/** Driven: the body turns (within limit a tick) toward where it's going. */
	private void turnBody(Vec3 v, double limit) {
		if (v.x * v.x + v.z * v.z < 1.0E-4) return;
		float want = (float) (Mth.atan2(v.z, v.x) * Mth.RAD_TO_DEG) - 90.0F;
		mob.setYRot(rotlerp(mob.getYRot(), want, (float) Math.toDegrees(limit)));
		mob.yBodyRot = mob.getYRot();
	}
}
