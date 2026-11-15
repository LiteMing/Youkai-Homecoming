package dev.xkmc.youkaishomecoming.content.entity.flight;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Tick-independent path geometry; actual movement determines ordered waypoint receipts. */
public final class FlightFollower {

	public enum Pacing { ROUTE, COMBAT }

	private final FlightPath path;
	private final Pacing pacing;
	private Vec3 previousPosition;
	private double distance;
	private int reached;

	public FlightFollower(FlightPath path, Vec3 position, Pacing pacing) {
		this.path = path;
		this.pacing = pacing;
		previousPosition = position;
	}

	public int reached() { return reached; }
	public int size() { return path.size(); }
	public boolean completed() { return reached == path.size(); }
	public double distance() { return distance; }
	public Vec3 nextWaypoint() { return path.waypoint(Math.min(reached, path.size() - 1)); }

	/** Local steering may rejoin this segment, but never bypass its mandatory endpoint. */
	public Vec3 guidancePosition(double blocks) {
		return path.sample(Math.min(path.end(Math.min(reached, path.size() - 1)), distance + Math.max(0, blocks))).position();
	}

	/** A spell can move the body without completing authored flight waypoints. */
	public void rebase(Vec3 position) { previousPosition = position; }
	public Vec3 lookAheadPosition(double blocks) { return path.sample(Math.min(path.length(), distance + Math.max(0, blocks))).position(); }

	public Vec3 desiredVelocity(Vec3 position, Vec3 velocity, FlightSettings settings, @Nullable Vec3 enemy) {
		return desiredVelocity(position, velocity, settings, enemy, Vec3.ZERO);
	}

	/** Automatic pursuit can feed forward observed target motion; authored routes keep zero feed-forward. */
	public Vec3 desiredVelocity(Vec3 position, Vec3 velocity, FlightSettings settings, @Nullable Vec3 enemy, Vec3 enemyVelocity) {
		// Actual swept movement, not a curve parameter, confirms each intermediate waypoint.
		double after = 0;
		while (reached < path.size()) {
			double hit = sphereEntry(previousPosition, position, path.waypoint(reached), settings.arrivalRadius(), after);
			if (!Double.isFinite(hit)) break;
			if (reached == path.size() - 1 && velocity.length() > settings.maxAcceleration()) break;
			after = hit;
			reached++;
		}
		previousPosition = position;
		if (completed()) return Vec3.ZERO;

		double window = settings.lookAhead() + velocity.length() * 2;
		double signedSpeed = settings.cruiseSpeed();
		if (enemy != null) signedSpeed = pacingSpeed(signedSpeed, settings.targetDistance(), settings.distanceSpeedFactor(),
				position.subtract(enemy), path.sample(distance).tangent());
		if (enemy != null) signedSpeed += enemyVelocity.dot(path.sample(distance).tangent());
		// Authored routes must keep making progress. Distance pacing can return to
		// cruise, never stop/retrace the route to wait for a player. Curve/arrival
		// braking and world safety gates still apply below this pacing floor.
		if (pacing == Pacing.ROUTE) signedSpeed = Math.max(settings.cruiseSpeed(), signedSpeed);
		boolean reverse = signedSpeed < 0;
		double terminalSpeed = reverse ? 0 : Math.min(settings.maxSpeed(), Math.max(0, enemyVelocity.dot(path.sample(path.length()).tangent())));
		// A foldback shares world coordinates with an earlier segment. Only the commanded
		// direction may move the geometric cursor; nearest-point ties cannot undo a turn.
		distance = path.closest(position, reverse ? Math.max(0, distance - window) : distance,
				reverse ? distance : Math.min(path.end(reached), distance + window));
		double horizon = settings.lookAhead() + velocity.lengthSqr() / (2 * settings.maxAcceleration());
		double limit = path.speedLimit(distance, horizon, settings.maxAcceleration(), settings.maxSpeed(), reverse, terminalSpeed);
		Vec3 target = path.sample(reverse ? Math.max(0, distance - settings.lookAhead())
				: Math.min(path.end(reached), distance + settings.lookAhead())).position();
		Vec3 delta = target.subtract(position);
		// At the final endpoint, or after overshooting a mandatory waypoint, converge from the real pose.
		if (delta.lengthSqr() < 1.0e-8 && !reverse) delta = path.waypoint(reached).subtract(position);
		boolean endpoint = !reverse && reached == path.size() - 1 || reverse && distance < settings.lookAhead();
		if (endpoint) limit = Math.min(limit, Math.sqrt(terminalSpeed * terminalSpeed + 2 * settings.maxAcceleration()
				* Math.max(0, delta.length() - settings.arrivalRadius() * 0.5)));
		// Projection can be at the route end while a knockback leaves the body off the path.
		if (limit < 1.0e-8 && delta.length() > settings.arrivalRadius())
			limit = Math.min(settings.maxSpeed(), Math.sqrt(2 * settings.maxAcceleration() * delta.length()));
		return delta.normalize().scale(Math.min(Math.abs(signedSpeed), limit));
	}

	/** Positive means forward on the authored path; negative retraces only its already available portion. */
	public static double pacingSpeed(double cruise, double desiredDistance, double coefficient, Vec3 away, Vec3 tangent) {
		return cruise + coefficient * (desiredDistance - away.length()) * away.normalize().dot(tangent);
	}

	/** External knockback is recovered over several ticks, rather than clipped or teleported away. */
	public static Vec3 accelerate(Vec3 actual, Vec3 desired, double maximumAcceleration) {
		Vec3 change = desired.subtract(actual);
		return actual.add(change.length() <= maximumAcceleration ? change : change.normalize().scale(maximumAcceleration));
	}

	private static double sphereEntry(Vec3 start, Vec3 end, Vec3 center, double radius, double after) {
		Vec3 delta = end.subtract(start), offset = start.subtract(center);
		if (start.lerp(end, after).distanceToSqr(center) <= radius * radius) return after;
		double a = delta.lengthSqr(), b = offset.dot(delta), c = offset.lengthSqr() - radius * radius;
		double discriminant = b*b - a*c;
		if (a < 1.0e-12 || discriminant < 0) return Double.NaN;
		double enter = (-b - Math.sqrt(discriminant)) / a, leave = (-b + Math.sqrt(discriminant)) / a;
		return leave >= after && enter <= 1 ? Math.max(after, enter) : Double.NaN;
	}
}
