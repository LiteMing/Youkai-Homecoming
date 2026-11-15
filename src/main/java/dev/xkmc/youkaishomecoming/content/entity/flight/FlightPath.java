package dev.xkmc.youkaishomecoming.content.entity.flight;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Immutable, arc-length sampled Hermite path. World position never becomes a clock. */
public final class FlightPath {

	private static final int SAMPLES_PER_SEGMENT = 32;
	private final List<Vec3> points;
	private final List<Sample> samples = new ArrayList<>();
	private final double[] ends;
	private double profileAcceleration = Double.NaN, profileMaximum = Double.NaN;
	private double[] forwardSpeedProfile, reverseSpeedProfile;

	public record Sample(double distance, Vec3 position, Vec3 tangent, double curvature) {}

	public FlightPath(Vec3 start, Vec3 velocity, List<Vec3> waypoints) {
		this(start, velocity, waypoints, 1);
	}

	/** Local obstacle curves may shorten tangents to stay inside a verified corridor. */
	public FlightPath(Vec3 start, Vec3 velocity, List<Vec3> waypoints, double tangentScale) {
		this(start, velocity, waypoints, tangentScale, null);
	}

	/** Replace disposable detour corners with tangent-aligned entry and exit points. */
	static FlightPath roundedDetour(Vec3 start, Vec3 velocity, List<Vec3> waypoints, double scale, double clearance, double maxOffset) {
		// Widen the whole approach to a corner, then fit its entry and exit. Offsetting
		// only the turn point creates a new kink when the path joins the next leg.
		Vec3 span = waypoints.get(waypoints.size() - 1).subtract(start).multiply(1, 0, 1);
		Vec3 side = new Vec3(-span.z, 0, span.x).normalize();
		var widened = new ArrayList<Vec3>();
		for (int i = 0; i < waypoints.size() - 1; i++) {
			Vec3 point = waypoints.get(i);
			double offset = point.subtract(start).dot(side);
			double available = maxOffset <= 0 ? 0 : Math.max(0, maxOffset + clearance - Math.abs(offset));
			double widening = Math.copySign(Math.min(available, Math.min(clearance, Math.abs(offset) * .5) * scale), offset);
			widened.add(point.add(side.scale(widening)));
		}
		widened.add(waypoints.get(waypoints.size() - 1));
		var corners = new ArrayList<Vec3>();
		Vec3 previous = start;
		for (int i = 0; i < widened.size(); i++) {
			Vec3 point = widened.get(i);
			if (i + 1 < widened.size() && point.subtract(previous).normalize()
					.dot(widened.get(i + 1).subtract(point).normalize()) > .9999) continue;
			corners.add(point);
			previous = point;
		}
		var points = new ArrayList<Vec3>();
		var directions = new ArrayList<Vec3>();
		directions.add(velocity.lengthSqr() > 1.0e-8 ? velocity.normalize() : corners.get(0).subtract(start).normalize());
		previous = start;
		for (int i = 0; i + 1 < corners.size(); i++) {
			Vec3 corner = corners.get(i);
			Vec3 incoming = corner.subtract(previous), outgoing = corners.get(i + 1).subtract(corner);
			double trim = Math.min(incoming.length(), outgoing.length()) * .45 * scale;
			Vec3 entryDirection = incoming.normalize(), exitDirection = outgoing.normalize();
			points.add(corner.subtract(entryDirection.scale(trim)));
			points.add(corner.add(exitDirection.scale(trim)));
			directions.add(entryDirection);
			directions.add(exitDirection);
			previous = corner;
		}
		Vec3 end = corners.get(corners.size() - 1);
		points.add(end);
		directions.add(end.subtract(previous).normalize());
		return new FlightPath(start, velocity, points, 1, directions);
	}

	private FlightPath(Vec3 start, Vec3 velocity, List<Vec3> waypoints, double tangentScale, List<Vec3> directions) {
		if (waypoints.isEmpty()) throw new IllegalArgumentException("Flight requires waypoints");
		if (!Double.isFinite(tangentScale) || tangentScale <= 0 || tangentScale > 1) throw new IllegalArgumentException("Invalid tangent scale");
		var nodes = new ArrayList<Vec3>();
		nodes.add(start);
		nodes.addAll(waypoints);
		points = List.copyOf(nodes);
		ends = new double[waypoints.size()];
		var tangents = new ArrayList<Vec3>();
		for (int i = 0; i < points.size(); i++) {
			Vec3 before = i == 0 ? points.get(1).subtract(start) : points.get(i).subtract(points.get(i - 1));
			Vec3 after = i == points.size() - 1 ? before : points.get(i + 1).subtract(points.get(i));
			Vec3 direction = before.normalize().add(after.normalize()).normalize();
			if (i == 0 && velocity.lengthSqr() > 1.0e-8) direction = velocity.normalize();
			tangents.add(direction.scale(Math.min(before.length(), after.length()) * tangentScale));
		}
		double distance = 0;
		Vec3 previous = start;
		for (int i = 0; i < waypoints.size(); i++) {
			Vec3 p = points.get(i), q = points.get(i + 1), a = tangents.get(i), b = tangents.get(i + 1);
			if (directions != null) {
				double span = p.distanceTo(q);
				a = directions.get(i).scale(span);
				b = directions.get(i + 1).scale(span);
			}
			for (int j = i == 0 ? 0 : 1; j <= SAMPLES_PER_SEGMENT; j++) {
				double t = (double) j / SAMPLES_PER_SEGMENT;
				Vec3 position = p.scale(2*t*t*t - 3*t*t + 1).add(a.scale(t*t*t - 2*t*t + t))
						.add(q.scale(-2*t*t*t + 3*t*t)).add(b.scale(t*t*t - t*t));
				Vec3 first = p.scale(6*t*t - 6*t).add(a.scale(3*t*t - 4*t + 1))
						.add(q.scale(-6*t*t + 6*t)).add(b.scale(3*t*t - 2*t));
				Vec3 second = p.scale(12*t - 6).add(a.scale(6*t - 4))
						.add(q.scale(-12*t + 6)).add(b.scale(6*t - 2));
				double curvature = first.lengthSqr() < 1.0e-10 ? Double.POSITIVE_INFINITY
						: first.cross(second).length() / Math.pow(first.length(), 3);
				distance += position.distanceTo(previous);
				samples.add(new Sample(distance, position, first.normalize(), curvature));
				previous = position;
			}
			ends[i] = distance;
		}
	}

	public int size() { return ends.length; }
	public Vec3 waypoint(int index) { return points.get(index + 1); }
	public double end(int index) { return ends[index]; }
	public double length() { return ends[ends.length - 1]; }

	public Sample sample(double distance) {
		double s = Math.max(0, Math.min(length(), distance));
		int index = indexAt(s);
		if (index == samples.size() - 1) return samples.get(index);
		Sample a = samples.get(index), b = samples.get(index + 1);
		double t = (s - a.distance) / Math.max(1.0e-12, b.distance - a.distance);
		return new Sample(s, a.position.lerp(b.position, t), a.tangent.lerp(b.tangent, t).normalize(),
				Math.max(a.curvature, b.curvature));
	}

	/** Bounded projection cannot jump to a future branch at a self-intersection. */
	public double closest(Vec3 position, double lower, double upper) {
		double best = lower, error = Double.POSITIVE_INFINITY;
		for (int i = indexAt(lower); i < samples.size() - 1 && samples.get(i).distance <= upper; i++) {
			Sample a = samples.get(i), b = samples.get(i + 1);
			Vec3 delta = b.position.subtract(a.position);
			double t = delta.lengthSqr() < 1.0e-12 ? 0
					: position.subtract(a.position).dot(delta) / delta.lengthSqr();
			double s = Math.max(lower, Math.min(upper, a.distance + Math.max(0, Math.min(1, t)) * (b.distance - a.distance)));
			double candidate = sample(s).position.distanceToSqr(position);
			if (candidate < error) { best = s; error = candidate; }
		}
		return best;
	}

	/** Moving-target pursuit joins a moving endpoint instead of braking to a stationary stop. */
	public double speedLimit(double distance, double acceleration, double maximum, boolean reverse,
			double terminalSpeed, double currentSpeed) {
		ensureSpeedProfiles(acceleration, maximum);
		double s = Math.max(0, Math.min(length(), distance));
		double projected = Math.max(0, Math.min(length(), s + (reverse ? -currentSpeed : currentSpeed)));
		double limit = profileAt(reverse ? reverseSpeedProfile : forwardSpeedProfile, projected);
		return Math.min(limit, Math.sqrt(terminalSpeed * terminalSpeed
				+ 2 * acceleration * (reverse ? projected : length() - projected)));
	}

	/**
	 * A one-sample curvature minimum can move behind the actor between ticks and make its speed cap rise
	 * while the actor is still entering the same corner. Propagate every downstream curvature cap
	 * backwards once so the entire approach follows one acceleration-feasible profile.
	 */
	private void ensureSpeedProfiles(double acceleration, double maximum) {
		if (forwardSpeedProfile != null && Double.compare(profileAcceleration, acceleration) == 0
				&& Double.compare(profileMaximum, maximum) == 0) return;
		int count = samples.size();
		var curveLimits = new double[count];
		forwardSpeedProfile = new double[count];
		reverseSpeedProfile = new double[count];
		for (int i = 0; i < count; i++) {
			double curvature = samples.get(i).curvature;
			double squared = curvature < 1.0e-10 ? maximum * maximum : acceleration / curvature;
			curveLimits[i] = Math.sqrt(Math.min(maximum * maximum, squared));
		}
		forwardSpeedProfile[count - 1] = curveLimits[count - 1];
		for (int i = count - 2; i >= 0; i--) {
			double distance = samples.get(i + 1).distance - samples.get(i).distance;
			double reachable = Math.sqrt(forwardSpeedProfile[i + 1] * forwardSpeedProfile[i + 1]
					+ 2 * acceleration * Math.max(0, distance));
			forwardSpeedProfile[i] = Math.min(curveLimits[i], reachable);
		}
		reverseSpeedProfile[0] = curveLimits[0];
		for (int i = 1; i < count; i++) {
			double distance = samples.get(i).distance - samples.get(i - 1).distance;
			double reachable = Math.sqrt(reverseSpeedProfile[i - 1] * reverseSpeedProfile[i - 1]
					+ 2 * acceleration * Math.max(0, distance));
			reverseSpeedProfile[i] = Math.min(curveLimits[i], reachable);
		}
		profileAcceleration = acceleration;
		profileMaximum = maximum;
	}

	private double profileAt(double[] profile, double distance) {
		int index = indexAt(distance);
		if (index >= samples.size() - 1) return profile[index];
		Sample a = samples.get(index), b = samples.get(index + 1);
		double t = (distance - a.distance) / Math.max(1.0e-12, b.distance - a.distance);
		return Math.sqrt(profile[index] * profile[index] * (1 - t) + profile[index + 1] * profile[index + 1] * t);
	}

	private int indexAt(double distance) {
		int low = 0, high = samples.size() - 1;
		while (low < high) {
			int mid = (low + high + 1) >>> 1;
			if (samples.get(mid).distance <= distance) low = mid; else high = mid - 1;
		}
		return low;
	}
}
