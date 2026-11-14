package dev.xkmc.youkaishomecoming.content.entity.flight;

import dev.xkmc.youkaishomecoming.init.data.YHModConfig;

/** Per-route overrides; all gameplay defaults are owned by the COMMON config. */
public record FlightSettings(double cruiseSpeed, double maxSpeed, double maxAcceleration,
		double lookAhead, double arrivalRadius, double targetDistance, double distanceSpeedFactor, Facing facing) {

	public enum Facing { TRAVEL, TARGET }

	public FlightSettings {
		if (!positive(cruiseSpeed) || !positive(maxSpeed) || cruiseSpeed > maxSpeed || maxSpeed > 4
				|| !positive(maxAcceleration) || maxAcceleration > 4 || !positive(lookAhead) || lookAhead > 128
				|| !positive(arrivalRadius) || arrivalRadius > 32 || !positive(targetDistance) || targetDistance > 256
				|| !Double.isFinite(distanceSpeedFactor) || distanceSpeedFactor < 0 || distanceSpeedFactor > 4 || facing == null)
			throw new IllegalArgumentException("Invalid flight settings");
	}

	private static boolean positive(double value) { return Double.isFinite(value) && value > 0; }

	public static FlightSettings defaults() {
		var c = YHModConfig.COMMON;
		return new FlightSettings(Math.min(c.flightCruiseSpeed.get(), c.flightMaxSpeed.get()), c.flightMaxSpeed.get(), c.flightMaxAcceleration.get(),
				c.flightLookAhead.get(), c.flightArrivalRadius.get(), c.flightTargetDistance.get(),
				c.flightDistanceSpeedFactor.get(), Facing.TARGET);
	}
}
