package net.season6.railworks.train;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.NewMinecartBehavior;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.season6.railworks.CartPhysics;
import net.season6.railworks.Railworks;
import net.season6.railworks.car.LocomotiveEntity;
import net.season6.railworks.car.TenderEntity;

/**
 * One running train (server side, rebuilt from the saved coupling links when needed). Only the head
 * car runs vanilla's minecart physics; every other car is placed each tick along the head's recorded
 * track at a fixed spacing, with matching sub-steps so clients interpolate it smoothly. That keeps the
 * train rigid at full speed through curves and slopes.
 *
 * Speed: power (engine cars, only while there is fuel) against weight (all cars) gives a level 0-4 on
 * the same scale as Momentum: power >= weight = Momentum IV (top speed with powered rails ~50 apart),
 * no fuel or no engine = a plain cart (powered rails nearly back to back). Each burn (a powered rail
 * under the head) costs {@link Trains#BURN_FUEL} per engine car.
 */
public final class Train {
	private static final double STEP = 0.5;

	final List<AbstractMinecart> cars;
	final List<UUID> ids;
	private final TrainPath path = new TrainPath();
	private final double[] carS;
	private final Map<UUID, Vec3> lastPos = new HashMap<>();
	private final List<LocomotiveEntity> locomotives = new ArrayList<>();
	private final List<TenderEntity> tenders = new ArrayList<>();
	private double power, weight, level;
	private int engines;
	private boolean fueled;
	private Vec3 heading = Vec3.ZERO;
	private int hornCooldown;

	Train(List<AbstractMinecart> cars) {
		this.cars = List.copyOf(cars);
		this.ids = cars.stream().map(Entity::getUUID).toList();
		this.carS = new double[cars.size()];
		for (int i = cars.size() - 1; i >= 0; i--) path.add(cars.get(i).position());
		// s of each car's own point (tail first in the path)
		for (int i = 0; i < cars.size(); i++) carS[i] = nearestS(cars.get(i).position());
		for (AbstractMinecart car : cars) {
			lastPos.put(car.getUUID(), car.position());
			if (car instanceof LocomotiveEntity loco) locomotives.add(loco);
			if (car instanceof TenderEntity tender) tenders.add(tender);
			weight += TrainCar.weightOf(car);
			double p = TrainCar.powerOf(car);
			if (p > 0) {
				power += p;
				engines++;
			}
		}
		if (cars.size() > 1) {
			Vec3 d = cars.get(0).position().subtract(cars.get(1).position());
			heading = new Vec3(d.x, 0.0, d.z).lengthSqr() > 1.0E-6 ? new Vec3(d.x, 0.0, d.z).normalize() : Vec3.ZERO;
		}
	}

	private double nearestS(Vec3 pos) {
		double best = path.headS(), bestD = Double.MAX_VALUE;
		for (double s = path.startS(); s <= path.headS() + 1.0E-6; s += 0.1) {
			double d = path.at(s).distanceToSqr(pos);
			if (d < bestD) {
				bestD = d;
				best = s;
			}
		}
		return best;
	}

	AbstractMinecart head() {
		return cars.getFirst();
	}

	/** Level 0-4 (Momentum scale) from power/weight, this tick. */
	double level() {
		return level;
	}

	double kick() {
		return CartPhysics.kickAt(level);
	}

	public double dragMul() {
		return CartPhysics.dragAt(level);
	}

	/** The head hit a powered rail: burn fuel for every engine car (the speed boost uses this tick's level). */
	public double onBoostKick() {
		double kick = kick();
		if (fueled) {
			int cost = Trains.BURN_FUEL * engines;
			for (LocomotiveEntity loco : locomotives) {
				int take = Math.min(cost, loco.fuel());
				if (take > 0 && loco.useFuel(take)) cost -= take;
				if (cost <= 0) break;
			}
		}
		return kick;
	}

	private int fuelPool() {
		int total = 0;
		for (LocomotiveEntity loco : locomotives) total += loco.fuel();
		return total;
	}

	void update(ServerLevel level) {
		AbstractMinecart head = head();

		// Fuel: locomotives keep ~2 coal in the tank, topped up from tenders (one item per tick).
		if (!locomotives.isEmpty()) {
			LocomotiveEntity first = locomotives.getFirst();
			if (first.fuel() < 3200) {
				for (TenderEntity tender : tenders) {
					int ticks = tender.takeFuel(level);
					if (ticks > 0) {
						first.addFuel(ticks);
						break;
					}
				}
			}
		}
		fueled = !locomotives.isEmpty() && engines > 0 && fuelPool() >= Trains.BURN_FUEL * engines;
		this.level = 4.0 * Math.min(1.0, (fueled ? power : 0.0) / Math.max(1.0, weight));

		for (AbstractMinecart car : cars) {
			if (car instanceof TrainCar t && t.power() > 0 && !Boolean.valueOf(fueled).equals(car.getAttached(Trains.FUELED))) car.setAttached(Trains.FUELED, fueled);
		}

		// Trains don't reverse (the cars behind are laid out along the track the head came from). A head
		// pushed or rolled backwards this tick is put back where it was, so the track never doubles back.
		Vec3 hv = head.getDeltaMovement();
		Vec3 hvFlat = new Vec3(hv.x, 0.0, hv.z);
		Vec3 lastHead = lastPos.getOrDefault(head.getUUID(), head.position());
		Vec3 back = head.position().subtract(lastHead);
		boolean snapped = false;
		if (cars.size() > 1 && heading.lengthSqr() > 0 && (hvFlat.dot(heading) < -1.0E-4 || new Vec3(back.x, 0.0, back.z).dot(heading) < -1.0E-4)) {
			head.setPos(lastHead);
			snapped = true;
			head.setDeltaMovement(Vec3.ZERO);
			hvFlat = Vec3.ZERO;
		}

		driver(level);

		// Record the head's track this tick (its physics sub-steps, then where it ended).
		if (!snapped && head.getBehavior() instanceof NewMinecartBehavior behavior && behavior instanceof StepMark mark) {
			List<NewMinecartBehavior.MinecartStep> steps = behavior.lerpSteps;
			for (int i = Math.max(0, mark.railworks$stepMark()); i < steps.size(); i++) path.add(steps.get(i).position());
		}
		path.add(head.position());
		Vec3 moved = head.position().subtract(lastPos.getOrDefault(head.getUUID(), head.position()));
		if (moved.horizontalDistanceSqr() > 1.0E-6) heading = new Vec3(moved.x, 0.0, moved.z).normalize();
		double headS = path.headS();
		carS[0] = headS;
		double speed = hvFlat.length();

		for (int i = 1; i < cars.size(); i++) {
			AbstractMinecart car = cars.get(i);
			double target = Math.max(path.startS(), headS - i * Trains.SPACING);
			double from = carS[i];
			if (Math.abs(target - from) > 1.0E-4) {
				int n = Math.clamp((int) Math.ceil(Math.abs(target - from) / STEP), 1, 8);
				NewMinecartBehavior behavior = car.getBehavior() instanceof NewMinecartBehavior b ? b : null;
				for (int k = 1; k <= n; k++) {
					double s = from + (target - from) * k / n;
					place(level, car, path.at(s), path.dirAt(s), speed);
					if (behavior != null) {
						behavior.lerpSteps.add(new NewMinecartBehavior.MinecartStep(car.position(), car.getDeltaMovement(), car.getYRot(), car.getXRot(), 1.0F / n));
					}
				}
				carS[i] = target;
			} else if (speed < 1.0E-4) {
				car.setDeltaMovement(Vec3.ZERO);
			}
		}
		path.trimBefore(headS - cars.size() * Trains.SPACING - 4.0);

		for (AbstractMinecart car : cars) lastPos.put(car.getUUID(), car.position());
		if (head.tickCount % 10 == 0) hud(level, speed);
	}

	private static void place(ServerLevel level, AbstractMinecart car, Vec3 pos, Vec3 dir, double speed) {
		car.setPos(pos);
		car.setDeltaMovement(dir.scale(speed));
		BlockPos railPos = car.getCurrentBlockPosOrRailBelow();
		BlockState rail = level.getBlockState(railPos);
		boolean onRail = BaseRailBlock.isRail(rail);
		car.setOnRails(onRail);
		if (onRail && car.getBehavior() instanceof NewMinecartBehavior behavior) behavior.adjustToRails(railPos, rail, false);
	}

	/** A player in a locomotive drives: back = brake, jump = horn. */
	private void driver(ServerLevel level) {
		if (hornCooldown > 0) hornCooldown--;
		for (LocomotiveEntity loco : locomotives) {
			if (!(loco.getFirstPassenger() instanceof ServerPlayer driver)) continue;
			Input input = driver.getLastClientInput();
			if (input.backward()) {
				Vec3 v = head().getDeltaMovement().scale(0.82);
				head().setDeltaMovement(v.lengthSqr() < 1.0E-4 ? Vec3.ZERO : v);
			}
			if (input.jump() && hornCooldown == 0) {
				hornCooldown = 70;
				level.playSound(null, loco.getX(), loco.getY(), loco.getZ(), Railworks.LOCOMOTIVE_HORN, SoundSource.NEUTRAL, 5.0F, 1.0F);
			}
			return;
		}
	}

	private void hud(ServerLevel level, double speed) {
		Component line = Trains.summary(level, this, speed * 20.0);
		for (AbstractMinecart car : cars) {
			for (Entity passenger : car.getPassengers()) {
				if (passenger instanceof ServerPlayer player) player.sendOverlayMessage(line);
			}
		}
	}

	// --- for Trains.summary ---
	int carCount() {
		return cars.size();
	}

	double power() {
		return power;
	}

	double weight() {
		return weight;
	}

	boolean hasLocomotive() {
		return !locomotives.isEmpty();
	}

	boolean fueled() {
		return fueled;
	}

	/** Fuel aboard in coal (locomotive tanks + tenders). */
	double coal(ServerLevel level) {
		int ticks = fuelPool();
		for (TenderEntity tender : tenders) ticks += tender.storedFuel(level);
		return ticks / 1600.0;
	}

	static Component noFuel() {
		return Component.translatable("railworks.hud.no_fuel").withStyle(ChatFormatting.RED);
	}
}
