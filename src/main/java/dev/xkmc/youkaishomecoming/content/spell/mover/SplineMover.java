package dev.xkmc.youkaishomecoming.content.spell.mover;

import dev.xkmc.l2serial.serialization.SerialClass;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Catmull-Rom through the specified points, traversed by approximate arc length. */
@SerialClass
public final class SplineMover extends TargetPosMover {

	@SerialClass.SerialField
	private final ArrayList<Vec3> points = new ArrayList<>();

	@SerialClass.SerialField
	private int duration = 60;

	@SerialClass.SerialField
	private boolean closed = false;

	@Deprecated
	public SplineMover() {
	}

	/**
	 * @param points   absolute world positions the spline passes through
	 * @param duration total ticks to traverse the entire spline
	 * @param closed   if true, the spline loops (last point connects back to first)
	 */
	public SplineMover(List<Vec3> points, int duration, boolean closed) {
		// Repeated points, including a duplicate closing point, have no arc length.
		for (var point : points) {
			if (this.points.isEmpty() || !point.equals(this.points.get(this.points.size() - 1))) this.points.add(point);
		}
		int last = this.points.size() - 1;
		if (closed && last > 0 && this.points.get(0).equals(this.points.get(last))) this.points.remove(last);
		this.duration = Math.max(1, duration);
		this.closed = closed;
	}

	@Override
	public Vec3 pos(MoverInfo info) {
		return pos(info.tick());
	}

	private static final int SAMPLES_PER_SEGMENT = 24;
	private transient double[] lengths;
	private transient Vec3 exitVelocity;

	public Vec3 pos(double tick) {
		if (points.size() < 2) return points.isEmpty() ? Vec3.ZERO : points.get(0);
		if (!closed && points.size() == 2) return points.get(0).lerp(points.get(1), Math.max(0, tick) / duration);
		if (lengths == null) measure();
		if (!closed && tick >= duration)
			return points.get(points.size() - 1).add(exitVelocity.scale(tick - duration));
		double fraction = tick / duration;
		if (closed) fraction -= Math.floor(fraction);
		if (fraction <= 0) return points.get(0);
		double distance = fraction * lengths[lengths.length - 1];
		if (distance <= 0) return points.get(0);
		int upper = java.util.Arrays.binarySearch(lengths, distance);
		if (upper >= 0) return evalSpline((double) upper / (lengths.length - 1));
		upper = -upper - 1;
		double local = (distance - lengths[upper - 1]) / (lengths[upper] - lengths[upper - 1]);
		return evalSpline((upper - 1 + local) / (lengths.length - 1));
	}

	private void measure() {
		int count = (closed ? points.size() : points.size() - 1) * SAMPLES_PER_SEGMENT;
		double[] distances = new double[count + 1];
		Vec3 previous = points.get(0);
		for (int i = 1; i <= count; i++) {
			Vec3 next = evalSpline((double) i / count);
			distances[i] = distances[i - 1] + next.distanceTo(previous);
			previous = next;
		}
		int last = points.size() - 1;
		exitVelocity = points.get(last).subtract(points.get(last - 1)).normalize().scale(distances[count] / duration);
		lengths = distances;
	}

	/**
	 * Evaluate the Catmull-Rom spline at parameter t (0..1 over the full path).
	 */
	private Vec3 evalSpline(double t) {
		int segmentCount = closed ? points.size() : points.size() - 1;
		if (segmentCount <= 0) {
			return points.isEmpty() ? Vec3.ZERO : points.get(0);
		}
		// Exact endpoint: avoid (int)1.0 → seg overflow clamping back to segment start
		if (!closed && t >= 1.0) {
			return points.get(points.size() - 1);
		}
		if (t <= 0) {
			return points.get(0);
		}
		double scaledT = t * segmentCount;
		int seg = (int) scaledT;
		double localT = scaledT - seg;

		if (!closed) {
			if (seg >= segmentCount) {
				return points.get(points.size() - 1);
			}
			localT = Math.min(localT, 1.0);
		} else {
			seg = seg % segmentCount;
		}

		// Get the 4 control points for this segment (p0, p1, p2, p3)
		Vec3 p0 = getPoint(seg - 1);
		Vec3 p1 = getPoint(seg);
		Vec3 p2 = getPoint(seg + 1);
		Vec3 p3 = getPoint(seg + 2);

		return catmullRom(p0, p1, p2, p3, localT);
	}

	/**
	 * Get a point by index, handling wrapping for closed splines
	 * and reflection for open splines.
	 */
	private Vec3 getPoint(int index) {
		int n = points.size();
		if (closed) {
			return points.get(((index % n) + n) % n);
		} else {
			// Reflect endpoints so the tangent stays at full speed at both ends.
			if (index < 0) return points.get(0).scale(2).subtract(points.get(1));
			if (index >= n) return points.get(n - 1).scale(2).subtract(points.get(n - 2));
			return points.get(index);
		}
	}

	/**
	 * Standard Catmull-Rom interpolation between p1 and p2.
	 * p0 and p3 are the neighboring points for tangent calculation.
	 */
	private static Vec3 catmullRom(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, double t) {
		double t2 = t * t;
		double t3 = t2 * t;

		// Catmull-Rom matrix coefficients (uniform)
		double c0 = -0.5 * t3 + t2 - 0.5 * t;
		double c1 = 1.5 * t3 - 2.5 * t2 + 1.0;
		double c2 = -1.5 * t3 + 2.0 * t2 + 0.5 * t;
		double c3 = 0.5 * t3 - 0.5 * t2;

		return p0.scale(c0).add(p1.scale(c1)).add(p2.scale(c2)).add(p3.scale(c3));
	}
}
