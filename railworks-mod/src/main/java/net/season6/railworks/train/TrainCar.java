package net.season6.railworks.train;

import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;

/**
 * A car of ours in a train. Train speed comes from power (engine cars with fuel) against weight (all
 * cars); vanilla minecarts in a train count as weight 1, no power.
 */
public interface TrainCar {
	double weight();

	/** Engine power (locomotive, boiler car); 0 for the rest. */
	default double power() {
		return 0.0;
	}

	static double weightOf(AbstractMinecart cart) {
		return cart instanceof TrainCar car ? car.weight() : 1.0;
	}

	static double powerOf(AbstractMinecart cart) {
		return cart instanceof TrainCar car ? car.power() : 0.0;
	}
}
