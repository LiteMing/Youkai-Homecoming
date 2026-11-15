package dev.xkmc.youkaishomecoming.content.entity.flight;

import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.function.Predicate;

/** On-demand sparse repairs of a blocked/long wall-hugging span, shortest candidates first.
 * Search is resumable; only world collision queries consume the shared tick budget.
 * A collision-only candidate remains available when comfortable clearance cannot fit a doorway.
 */
public final class FlightLocalPlanner {

	private record Candidate(List<Vec3> points, double cost) { }
	private record Obstruction(int segment, Vec3 entry, Vec3 exit) { }
	private static final class Yield extends RuntimeException {
		@Override public synchronized Throwable fillInStackTrace() { return this; }
	}
	private static final Yield YIELD = new Yield();
	private static final class Exhausted extends RuntimeException {
		@Override public synchronized Throwable fillInStackTrace() { return this; }
	}
	private static final Exhausted EXHAUSTED = new Exhausted();
	private final Vec3 start, goal;
	private final AABB body;
	private final Predicate<AABB> clear;
	private final FlightPlanningBudget budget;
	private final Object world;
	private final double clearance, maxOffset, wallRun, step, verticalCost;
	private final int limit, queryLimit;
	private final PriorityQueue<Candidate> open = new PriorityQueue<>(Comparator.comparingDouble(Candidate::cost));
	private final Set<List<Vec3>> seen = new HashSet<>();
	private final Map<AABB, Boolean> cache = new HashMap<>();
	private Candidate current, bestSafe;
	private List<Vec3> result;
	private List<Vec3> refineOnly;
	private int expanded;
	private long tick;
	private boolean finished;

	FlightLocalPlanner(Vec3 start, Vec3 goal, AABB body, Predicate<AABB> clear,
			FlightPlanningBudget budget, Object world) {
		this.start = start;
		this.goal = goal;
		this.body = body.move(start.scale(-1));
		this.clear = clear;
		this.budget = budget;
		this.world = world;
		var c = YHModConfig.COMMON;
		clearance = c.flightAvoidanceClearance.get();
		maxOffset = c.flightAvoidanceMaxOffset.get();
		wallRun = c.flightAvoidanceWallRun.get();
		step = Math.max(.25, Math.min(body.getXsize(), body.getZsize()) * .5);
		verticalCost = c.flightAvoidanceVerticalCost.get();
		limit = c.flightAvoidanceCandidates.get();
		queryLimit = c.flightAvoidanceQueryLimit.get();
		add(List.of(goal));
	}

	public boolean finished() { return finished; }
	public List<Vec3> result() { return result == null ? List.of() : result; }
	public int expanded() { return expanded; }
	void refineOnly(List<Vec3> points) { refineOnly = points; }

	void advance(long now) {
		if (finished) return;
		tick = now;
		try {
			if (refineOnly != null) { result = center(refineOnly); finished = true; return; }
			if (!query(body.move(goal))) { result = List.of(); finished = true; return; }
			while (current != null || !open.isEmpty()) {
				if (current == null) current = open.poll();
				Obstruction hard = obstruction(current.points, false);
				if (hard == null && (bestSafe == null || current.cost < bestSafe.cost)) bestSafe = current;
				Obstruction problem = hard != null ? hard : obstruction(current.points, true);
				if (hard == null && problem != null && bestSafe == current) {
					List<Vec3> centered = center(current.points);
					if (obstruction(centered, false) == null && obstruction(centered, true) == null) {
						result = centered; finished = true; return;
					}
				}
				if (problem == null) {
					result = center(current.points);
					finished = true;
					return;
				}
				if (expanded >= limit) break;
				expand(current, problem);
				expanded++;
				current = null;
			}
			result = bestSafe == null ? List.of() : center(bestSafe.points);
			finished = true;
		} catch (Yield ignored) {
			// Keep the candidate and its checked edges. Resume next tick, not from the root.
		} catch (Exhausted ignored) {
			// Bound cache memory and total work, even if every candidate contains many tiny turns.
			result = refineOnly != null ? refineOnly : bestSafe == null ? List.of() : bestSafe.points;
			finished = true;
		}
	}

	private boolean query(AABB box) {
		Boolean known = cache.get(box);
		if (known != null) return known;
		if (cache.size() >= queryLimit) throw EXHAUSTED;
		if (!budget.spend(world, tick, 1, false)) throw YIELD;
		boolean value = clear.test(box);
		cache.put(box, value);
		return value;
	}

	/** A chain of short full-body sweeps, rather than the huge bounding box of a diagonal. */
	private boolean segment(Vec3 from, Vec3 to) {
		int count = Math.max(1, (int) Math.ceil(from.distanceTo(to) / step));
		Vec3 previous = from;
		for (int i = 1; i <= count; i++) {
			Vec3 next = from.lerp(to, (double) i / count);
			if (!query(body.move(previous).expandTowards(next.subtract(previous)))) return false;
			previous = next;
		}
		return true;
	}

	private Obstruction obstruction(List<Vec3> points, boolean soft) {
		Vec3 from = start;
		for (int segment = 0; segment < points.size(); segment++) {
			Vec3 to = points.get(segment), direction = to.subtract(from).normalize();
			double length = from.distanceTo(to), run = 0, entry = -1;
			int count = Math.max(1, (int) Math.ceil(length / step));
			Vec3 previous = from;
			for (int i = 1; i <= count; i++) {
				double distance = length * i / count;
				Vec3 next = from.lerp(to, (double) i / count);
				AABB sweep = body.move(previous).expandTowards(next.subtract(previous));
				// Horizontal comfort never turns a nearby floor into a request to climb.
				boolean blocked = !query(soft ? sweep.inflate(clearance, 0, clearance) : sweep);
				if (blocked) {
					if (entry < 0) entry = Math.max(0, distance - length / count);
					run += length / count;
				} else if (entry >= 0) {
					if (!soft || run > wallRun) return span(segment, from, direction, length, entry, distance);
					entry = -1; run = 0;
				}
				previous = next;
			}
			if (entry >= 0 && (!soft || run > wallRun)) return span(segment, from, direction, length, entry, length);
			from = to;
		}
		return null;
	}

	private Obstruction span(int index, Vec3 from, Vec3 direction, double length, double entry, double exit) {
		double padding = Math.max(step, clearance);
		return new Obstruction(index, from.add(direction.scale(Math.max(0, entry - padding))),
				from.add(direction.scale(Math.min(length, exit + padding))));
	}

	private void expand(Candidate route, Obstruction span) {
		if (route.points.size() > 2 * limit) return;
		Vec3 from = span.segment == 0 ? start : route.points.get(span.segment - 1);
		Vec3 to = route.points.get(span.segment);
		Vec3 forward = to.subtract(from).normalize();
		Vec3 side = new Vec3(-forward.z, 0, forward.x).normalize();
		if (side.lengthSqr() < 1e-8) side = new Vec3(1, 0, 0);
		// Geometry, not random actor height: every offset is relative to this blocked span.
		Vec3[] directions = {side, side.scale(-1), new Vec3(0, -1, 0), new Vec3(0, 1, 0)};
		// Integer-radius samples include block-aligned openings such as door centers. Powers of two
		// can jump over a narrow but traversable gap, leaving only routes that go around the wall.
		double radiusStep = Math.max(1, Math.max(step, clearance));
		for (double radius = Math.min(maxOffset, radiusStep); ; radius = Math.min(maxOffset, radius + radiusStep)) {
			for (Vec3 direction : directions) {
				Vec3 a = span.entry.add(direction.scale(radius)), b = span.exit.add(direction.scale(radius));
				// Never walk incremental detours indefinitely away from the original altitude/route.
				if (distanceFromOriginal(a) > maxOffset || distanceFromOriginal(b) > maxOffset) continue;
				// This pair must actually bypass the detected interval before branching elsewhere.
				// Rejecting offsets still inside the same thick wall avoids combinatorial dead ends.
				if (!query(body.move(a)) || !query(body.move(b)) || !segment(a, b)) continue;
				var points = new ArrayList<>(route.points.subList(0, span.segment));
				points.add(a); if (a.distanceToSqr(b) > 1e-8) points.add(b);
				points.addAll(route.points.subList(span.segment, route.points.size()));
				add(List.copyOf(points));
			}
			if (radius >= maxOffset) break;
		}
	}

	private double distanceFromOriginal(Vec3 point) {
		Vec3 delta = goal.subtract(start);
		double t = delta.lengthSqr() < 1e-8 ? 0 : Math.max(0, Math.min(1, point.subtract(start).dot(delta) / delta.lengthSqr()));
		return point.distanceTo(start.add(delta.scale(t)));
	}

	private void add(List<Vec3> points) {
		// Bound queued alternatives as well as expansions (a wall must not create an exponential tree).
		if (seen.size() >= limit * 16 || !seen.add(points)) return;
		double cost = 0;
		Vec3 previous = start;
		for (Vec3 point : points) {
			cost += previous.distanceTo(point) + verticalCost * Math.abs(point.y - previous.y);
			previous = point;
		}
		open.add(new Candidate(points, cost));
	}

	/** Centre from the immutable polyline, never feed a shifted corner into the next cross-section.
	 * Vertical changes come from obstacle search, not from a nearby floor/ceiling pair.
	 */
	private List<Vec3> center(List<Vec3> points) {
		var simple = new ArrayList<Vec3>();
		Vec3 previous = start;
		for (int index = 0; index < points.size();) {
			int farthest = index;
			while (farthest + 1 < points.size() && segment(previous, points.get(farthest + 1))) farthest++;
			simple.add(points.get(farthest)); previous = points.get(farthest); index = farthest + 1;
		}
		var sampled = new ArrayList<Vec3>();
		previous = start;
		for (Vec3 endpoint : simple) {
			int count = Math.max(1, (int) Math.ceil(previous.distanceTo(endpoint) / Math.max(1, clearance * 2)));
			for (int i = 1; i < count; i++) sampled.add(previous.lerp(endpoint, (double) i / count));
			sampled.add(endpoint); previous = endpoint;
		}
		var centered = new ArrayList<Vec3>();
		for (int index = 0; index < sampled.size(); index++) {
			Vec3 point = sampled.get(index);
			if (index < sampled.size() - 1) {
				Vec3 before = index == 0 ? start : sampled.get(index - 1);
				Vec3 after = sampled.get(index + 1);
				Vec3 tangent = point.subtract(before).normalize().add(after.subtract(point).normalize());
				Vec3 side = new Vec3(-tangent.z, 0, tangent.x).normalize();
				if (side.lengthSqr() > 1e-8) point = centered(point, side);
			}
			centered.add(point);
		}
		previous = start;
		for (Vec3 point : centered) { if (!segment(previous, point)) return points; previous = point; }
		return List.copyOf(centered);
	}

	private Vec3 centered(Vec3 point, Vec3 axis) {
		double positive = room(point, axis), negative = room(point, axis.scale(-1));
		if (positive >= maxOffset && negative >= maxOffset) return point;
		double shift = positive >= maxOffset ? Math.max(0, clearance - negative)
				: negative >= maxOffset ? -Math.max(0, clearance - positive) : (positive - negative) * .5;
		Vec3 next = point.add(axis.scale(shift));
		return distanceFromOriginal(next) <= maxOffset && segment(point, next) ? next : point;
	}

	private double room(Vec3 point, Vec3 axis) {
		double low = 0, high = maxOffset;
		if (query(body.move(point).expandTowards(axis.scale(high)))) return high;
		for (int i = 0; i < 5; i++) {
			double mid = (low + high) * .5;
			if (query(body.move(point).expandTowards(axis.scale(mid)))) low = mid; else high = mid;
		}
		return low;
	}
}
