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

	public record Sample(double distance, Vec3 position, Vec3 tangent, double curvature) {}

	public FlightPath(Vec3 start, Vec3 velocity, List<Vec3> waypoints) {
		this(start, velocity, waypoints, 1);
	}

	/** Local obstacle curves may shorten tangents to stay inside a verified corridor. */
	public FlightPath(Vec3 start, Vec3 velocity, List<Vec3> waypoints, double tangentScale) {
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

	/** Curvature and stopping distance limit speed before a sharp turn or route end. */
	public double speedLimit(double distance, double horizon, double acceleration, double maximum, boolean reverse) {
		return speedLimit(distance, horizon, acceleration, maximum, reverse, 0);
	}

	/** Moving-target pursuit joins a moving endpoint instead of braking to a stationary stop. */
	public double speedLimit(double distance, double horizon, double acceleration, double maximum, boolean reverse, double terminalSpeed) {
		double limit = maximum;
		double lower = reverse ? Math.max(0, distance - horizon) : distance;
		double upper = reverse ? distance : Math.min(length(), distance + horizon);
		for (int i = indexAt(lower); i < samples.size() && samples.get(i).distance <= upper; i++) {
			Sample sample = samples.get(i);
			double curveSpeedSquared = sample.curvature < 1.0e-10 ? maximum * maximum : acceleration / sample.curvature;
			limit = Math.min(limit, Math.sqrt(curveSpeedSquared + 2 * acceleration * Math.abs(sample.distance - distance)));
		}
		return Math.min(limit, Math.sqrt(terminalSpeed * terminalSpeed + 2 * acceleration * (reverse ? distance : length() - distance)));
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
