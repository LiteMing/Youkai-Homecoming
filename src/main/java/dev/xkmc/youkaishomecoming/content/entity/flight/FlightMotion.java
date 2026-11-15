package dev.xkmc.youkaishomecoming.content.entity.flight;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.function.Function;
import java.util.function.UnaryOperator;

/** Resolve a safe server-side motion step independently of how the target was chosen. */
public final class FlightMotion {

	public record Step(Vec3 velocity, String blocked) { }

	private FlightMotion() { }

	public static Step step(Vec3 current, Vec3 desired, FlightSettings settings, AABB body,
			Function<AABB, String> blocked, UnaryOperator<Vec3> constrain, boolean anticipateBraking) {
		double acceleration = settings.maxAcceleration();
		if (desired.lengthSqr() > settings.maxSpeed() * settings.maxSpeed())
			desired = desired.normalize().scale(settings.maxSpeed());
		Vec3 velocity = constrain.apply(FlightFollower.accelerate(current, desired, acceleration));
		if (anticipateBraking && !FlightAvoidance.canBrake(velocity, acceleration, body, blocked)) {
			Vec3 braking = constrain.apply(FlightFollower.accelerate(current, Vec3.ZERO, acceleration));
			if (FlightAvoidance.canBrake(braking, acceleration, body, blocked)) velocity = braking;
		}
		String reason = blocked.apply(body.expandTowards(velocity));
		if (reason == null) return new Step(velocity, null);
		if (!reason.equals("BLOCKED_TERRAIN")) return new Step(Vec3.ZERO, reason);

		// At a closed corner, retain any safe part of the step without exceeding normal acceleration.
		Vec3 best = Vec3.ZERO;
		for (int mask = 0; mask < 8; mask++) {
			for (Vec3 motion : new Vec3[]{velocity, current}) {
				Vec3 aim = new Vec3((mask & 1) != 0 ? motion.x : 0, (mask & 2) != 0 ? motion.y : 0,
						(mask & 4) != 0 ? motion.z : 0);
				Vec3 candidate = constrain.apply(FlightFollower.accelerate(current, aim, acceleration));
				if (candidate.lengthSqr() > best.lengthSqr() && blocked.apply(body.expandTowards(candidate)) == null)
					best = candidate;
			}
		}
		return new Step(best, reason);
	}
}
