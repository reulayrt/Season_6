package net.season6.railworks.car;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Client side burn of an engine car: when the car as drawn rolls over a powered rail, its firebox
 * glows, it chuffs, and for a second smoke pours from its stack and flames from the firebox doors
 * at the car's current position, so the plume follows the train. (Server-side particles appear where
 * the cart really is, which at 60 b/s is several blocks ahead of where the client draws it.)
 *
 * Positions are body-model coordinates (0-16 = one block) turned into world space the way the
 * minecart renderer draws the display block: scale 0.75, raise by (displayOffset - 8) / 16, turn 90°,
 * lift 0.375, turn by the cart's yaw.
 */
public final class EngineFx {
	static final int LIT_TICKS = 20;

	private final double[] stack;
	private final double[][] doors;
	private Vec3 lastPos;
	private BlockPos lastRail;
	private int lit;

	EngineFx(double[] stack, double[]... doors) {
		this.stack = stack;
		this.doors = doors;
	}

	public boolean lit() {
		return lit > 0;
	}

	/** Every client tick of the car. */
	void tick(AbstractMinecart car, boolean fueled) {
		Level level = car.level();
		Vec3 pos = car.position();
		Vec3 from = lastPos == null || lastPos.distanceToSqr(pos) > 64.0 ? pos : lastPos;
		lastPos = pos;
		BlockPos hit = poweredRailBetween(level, from, pos);
		if (hit != null && !hit.equals(lastRail)) burst(car);
		lastRail = hit;

		RandomSource random = level.getRandom();
		if (lit > 0) {
			lit--;
			Vec3 top = at(car, stack);
			for (int i = 0; i < 2; i++) {
				level.addParticle(ParticleTypes.LARGE_SMOKE, top.x + jitter(random, 0.12), top.y, top.z + jitter(random, 0.12), 0.0, 0.09, 0.0);
			}
			if (lit % 2 == 0) level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, top.x, top.y, top.z, 0.0, 0.05, 0.0);
			for (double[] door : doors) {
				Vec3 d = at(car, door);
				level.addParticle(ParticleTypes.FLAME, d.x + jitter(random, 0.08), d.y + jitter(random, 0.15), d.z + jitter(random, 0.08), 0.0, 0.02, 0.0);
			}
		} else if (fueled && car.tickCount % 3 == 0 && car.getDeltaMovement().horizontalDistanceSqr() > 0.01) {
			Vec3 top = at(car, stack);
			level.addParticle(ParticleTypes.SMOKE, top.x, top.y, top.z, 0.0, 0.05, 0.0);
		}
	}

	private void burst(AbstractMinecart car) {
		lit = LIT_TICKS;
		Level level = car.level();
		RandomSource random = level.getRandom();
		Vec3 top = at(car, stack);
		level.playLocalSound(car.getX(), car.getY(), car.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.NEUTRAL, 0.9F, 0.5F + random.nextFloat() * 0.15F, false);
		level.playLocalSound(car.getX(), car.getY(), car.getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.NEUTRAL, 0.35F, 0.6F, false);
		level.playLocalSound(car.getX(), car.getY(), car.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.35F, 1.3F + random.nextFloat() * 0.2F, false);
		for (int i = 0; i < 2; i++) level.addParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, top.x, top.y, top.z, 0.0, 0.07, 0.0);
		for (int i = 0; i < 6; i++) level.addParticle(ParticleTypes.FLAME, top.x + jitter(random, 0.1), top.y, top.z + jitter(random, 0.1), 0.0, 0.06, 0.0);
		for (int i = 0; i < 3; i++) level.addParticle(ParticleTypes.LAVA, top.x, top.y, top.z, 0.0, 0.0, 0.0);
		for (double[] door : doors) {
			Vec3 d = at(car, door);
			for (int i = 0; i < 5; i++) level.addParticle(ParticleTypes.FLAME, d.x + jitter(random, 0.1), d.y + jitter(random, 0.2), d.z + jitter(random, 0.1), 0.0, 0.03, 0.0);
		}
	}

	private static BlockPos poweredRailBetween(Level level, Vec3 from, Vec3 to) {
		int n = Math.max(1, (int) Math.ceil(from.distanceTo(to) / 0.4));
		for (int k = 0; k <= n; k++) {
			BlockPos pos = BlockPos.containing(from.lerp(to, (double) k / n));
			for (BlockPos check : new BlockPos[] { pos, pos.below() }) {
				BlockState state = level.getBlockState(check);
				if (state.is(Blocks.POWERED_RAIL) && state.getValue(PoweredRailBlock.POWERED)) return check.immutable();
			}
		}
		return null;
	}

	/** Body-model point (0-16 units) → world position on this car. */
	static Vec3 at(AbstractMinecart car, double[] m) {
		double off = (car.getDisplayOffset() - 8) / 16.0;
		double lx = 0.75 * (m[2] / 16.0 - 0.5);
		double ly = 0.75 * (m[1] / 16.0 + off) + 0.375;
		double lz = 0.75 * (0.5 - m[0] / 16.0);
		double yaw = Math.toRadians(car.getYRot());
		double cos = Math.cos(yaw), sin = Math.sin(yaw);
		return new Vec3(car.getX() + lx * cos + lz * sin, car.getY() + ly, car.getZ() - lx * sin + lz * cos);
	}

	private static double jitter(RandomSource random, double r) {
		return (random.nextDouble() - 0.5) * 2.0 * r;
	}
}
