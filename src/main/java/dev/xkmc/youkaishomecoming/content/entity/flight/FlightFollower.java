package dev.xkmc.youkaishomecoming.content.entity.flight;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Tick-independent path geometry; actual movement determines ordered waypoint receipts. */
public final class FlightFollower {

	public enum Pacing { ROUTE, COMBAT }

	private final FlightPath path;
	private final Pacing pacing;
	private final boolean waypointReceipts;
	private Vec3 previousPosition;
	private double distance;
	private int reached;
	private boolean reversing;

	public FlightFollower(FlightPath path, Vec3 position, Pacing pacing) {
		this(path, position, pacing, true);
	}

	/** Local avoidance samples a smooth curve; its intermediate points are not mandatory route receipts. */
	public FlightFollower(FlightPath path, Vec3 position, Pacing pacing, boolean waypointReceipts) {
		this.path = path;
		this.pacing = pacing;
		this.waypointReceipts = waypointReceipts;
		previousPosition = position;
	}

	/** A combat detour can finish fitting after the actor has flown past its first samples. */
	boolean joinValidatedDetour(Vec3 position, double lookAhead, double radius, Predicate<Vec3> reachable) {
		double drift = position.distanceTo(path.sample(0).position());
		if (drift <= radius) return true;
		// Limit projection to the travelled prefix so a crossing later on the path is not selected.
		double join = path.closest(position, 0, Math.min(path.length(), drift + lookAhead));
		Vec3 entry = path.sample(join).position();
		if (entry.distanceTo(position) > radius || !reachable.test(entry)) return false;
		distance = join;
		return true;
	}

	public int reached() { return reached; }
	public int size() { return path.size(); }
	public boolean completed() { return reached == path.size(); }
	public double distance() { return distance; }
	public double remainingDistance() { return path.length() - distance; }
	public Vec3 nextWaypoint() { return path.waypoint(waypointReceipts ? Math.min(reached, path.size() - 1) : path.size() - 1); }

	/** A bounded snapshot of the remaining curve in the direction actually being followed. */
	List<Vec3> traceCurve() {
		double end = reversing ? 0 : path.length();
		int count = Math.min(95, (int) Math.ceil(Math.abs(end - distance) * 2));
		var points = new ArrayList<Vec3>(count + 1);
		points.add(path.sample(distance).position());
		for (int i = 1; i <= count; i++)
			points.add(path.sample(distance + (end - distance) * i / count).position());
		return points;
	}

	List<Vec3> traceWaypoints() {
		var points = new ArrayList<Vec3>();
		for (int i = 0; i < path.size() && points.size() < 32; i++) {
			if (reversing ? path.end(i) <= distance : path.end(i) >= distance) points.add(path.waypoint(i));
		}
		return points;
	}

	/** Follow the commanded direction; combat pacing may retrace the already flown part. */
	public Vec3 guidancePosition(double blocks) {
		double offset = Math.max(0, blocks);
		double end = waypointReceipts ? path.end(Math.min(reached, path.size() - 1)) : path.length();
		return path.sample(reversing ? Math.max(0, distance - offset)
				: Math.min(end, distance + offset)).position();
	}

	/** A spell can move the body without completing authored flight waypoints. */
	public void rebase(Vec3 position) { previousPosition = position; }
	public Vec3 lookAheadPosition(double blocks) { return path.sample(Math.min(path.length(), distance + Math.max(0, blocks))).position(); }

	public Vec3 desiredVelocity(Vec3 position, Vec3 velocity, FlightSettings settings, @Nullable Vec3 enemy) {
		return desiredVelocity(position, velocity, settings, enemy, Vec3.ZERO);
	}

	/** Automatic pursuit can feed forward observed target motion; authored routes keep zero feed-forward. */
	public Vec3 desiredVelocity(Vec3 position, Vec3 velocity, FlightSettings settings, @Nullable Vec3 enemy, Vec3 enemyVelocity) {
		return desiredVelocity(position, velocity, settings, enemy, enemyVelocity, null);
	}

	/** Temporary detours may retire a nearby corner only when the body can enter its next leg. */
	public Vec3 desiredVelocity(Vec3 position, Vec3 velocity, FlightSettings settings, @Nullable Vec3 enemy,
			Vec3 enemyVelocity, @Nullable Predicate<Vec3> canEnterNextLeg) {
		return desiredVelocity(position, velocity, settings, enemy, enemyVelocity, canEnterNextLeg, canEnterNextLeg);
	}

	Vec3 desiredVelocity(Vec3 position, Vec3 velocity, FlightSettings settings, @Nullable Vec3 enemy,
			Vec3 enemyVelocity, @Nullable Predicate<Vec3> canEnterNextLeg, @Nullable Predicate<Vec3> canBrakeFrom) {
		// Actual swept movement, not a curve parameter, confirms each intermediate waypoint.
		double after = 0;
		while (reached < path.size()) {
			int waypoint = waypointReceipts ? reached : path.size() - 1;
			double hit = sphereEntry(previousPosition, position, path.waypoint(waypoint), settings.arrivalRadius(), after);
			if (!Double.isFinite(hit)) break;
			if (waypointReceipts && canEnterNextLeg != null && reached + 1 < path.size()
					&& !canEnterNextLeg.test(path.waypoint(reached + 1))) break;
			if (waypoint == path.size() - 1 && velocity.length() > settings.maxAcceleration()) break;
			after = hit;
			if (waypointReceipts) reached++;
			else { reached = path.size(); break; }
		}
		previousPosition = position;
		if (completed()) { reversing = false; return Vec3.ZERO; }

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
		reversing = reverse;
		double terminalSpeed = reverse ? 0 : Math.min(settings.maxSpeed(), Math.max(0, enemyVelocity.dot(path.sample(path.length()).tangent())));
		// A foldback shares world coordinates with an earlier segment. Only the commanded
		// direction may move the geometric cursor; nearest-point ties cannot undo a turn.
		double routeEnd = waypointReceipts ? path.end(reached) : path.length();
		distance = path.closest(position, reverse ? Math.max(0, distance - window) : distance,
				reverse ? distance : Math.min(routeEnd, distance + window));
		double limit = path.speedLimit(distance, settings.maxAcceleration(), settings.maxSpeed(), reverse,
				terminalSpeed, velocity.length());
		double lookAheadEnd = waypointReceipts ? path.end(Math.min(reached, path.size() - 1)) : path.length();
		double targetDistance = reverse ? Math.max(0, distance - settings.lookAhead())
				: Math.min(lookAheadEnd, distance + settings.lookAhead());
		Vec3 target = path.sample(targetDistance).position();
		if (!waypointReceipts && !reverse && canEnterNextLeg != null) {
			double span = targetDistance - distance;
			for (int attempt = 0; attempt < 5 && span > .25; attempt++, span *= .5) {
				Vec3 candidate = path.sample(distance + span).position();
				if (canEnterNextLeg.test(candidate)) { target = candidate; break; }
			}
		}
		Vec3 delta = target.subtract(position);
		// At the final endpoint, or after overshooting a mandatory waypoint, converge from the real pose.
		if (delta.lengthSqr() < 1.0e-8 && !reverse)
			delta = path.waypoint(waypointReceipts ? reached : path.size() - 1).subtract(position);
		boolean endpoint = !reverse && (waypointReceipts ? reached == path.size() - 1 : distance + settings.lookAhead() >= path.length())
				|| reverse && distance < settings.lookAhead();
		if (endpoint) limit = Math.min(limit, Math.sqrt(terminalSpeed * terminalSpeed + 2 * settings.maxAcceleration()
				* Math.max(0, delta.length() - settings.arrivalRadius() * 0.5)));
		// Projection can be at the route end while a knockback leaves the body off the path.
		if (limit < 1.0e-8 && delta.length() > settings.arrivalRadius())
			limit = Math.min(settings.maxSpeed(), Math.sqrt(2 * settings.maxAcceleration() * delta.length()));
		double desiredSpeed = Math.min(Math.abs(signedSpeed), limit);
		Vec3 desired = delta.normalize().scale(desiredSpeed);
		if (!waypointReceipts && !reverse && canEnterNextLeg != null) {
			double span = targetDistance - distance;
			for (int attempt = 0; attempt < 6; attempt++) {
				Vec3 nextPosition = position.add(accelerate(velocity, desired, settings.maxAcceleration()));
				if (canBrakeFrom == null || canBrakeFrom.test(nextPosition)) break;
				span *= .5;
				if (span < .125) { desired = Vec3.ZERO; break; }
				Vec3 candidate = path.sample(distance + span).position();
				if (!canEnterNextLeg.test(candidate)) continue;
				delta = candidate.subtract(position);
				desired = delta.normalize().scale(desiredSpeed);
			}
		}
		return desired;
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
