package dev.xkmc.youkaishomecoming.content.entity.flight;

import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/** Bounded search over flyable curves, rather than picking a polyline and fitting just that one. */
public final class FlightCombatPlanner {
	private record Candidate(List<Vec3> points, boolean firingPosition, boolean primary) { }
	private record Choice(Candidate candidate, FlightPath path, double cost) { }

	private final FlightPlanningBudget budget;
	private final ArrayDeque<Candidate> candidates = new ArrayDeque<>();
	private final Map<Vec3, Boolean> openEndpoints = new HashMap<>();
	private Vec3 origin, tangent, previous, escapeHeading;
	private AABB body;
	private Candidate candidate;
	private FlightPath curve;
	@Nullable private FlightCombatTrace trace;
	public void trace(@Nullable FlightCombatTrace value) { trace = value; }
	private Choice best;
	private double distance, closeRun, wallCost, cost;
	private int checks, checkedThisTick;
	private long startedTick, workTick = Long.MIN_VALUE;

	FlightCombatPlanner(FlightPlanningBudget budget) { this.budget = budget; }

	public void reset() {
		candidates.clear();
		openEndpoints.clear();
		candidate = null;
		curve = null;
		best = null;
		origin = null;
	}

	public boolean pending() { return origin != null; }

	/** Both orbit directions are anchors; pursuit and retreat bend around their preferred radial leg. */
	public void begin(Vec3 start, Vec3 velocity, AABB bounds, List<Vec3> primary, List<Vec3> opposite,
			boolean firingPosition, Vec3 escapeHeading, FlightSettings settings, long tick) {
		reset();
		origin = start;
		this.escapeHeading = escapeHeading;
		tangent = velocity;
		body = bounds;
		checks = 0;
		startedTick = tick;
		var extra = new ArrayDeque<Candidate>();
		if (trace != null) {
			trace.beginPlan();
			Vec3 end = primary.get(primary.size() - 1);
			Vec3 forward = end.subtract(start).multiply(1, 0, 1).normalize();
			Vec3 side = new Vec3(-forward.z, 0, forward.x);
			double radius = Math.min(YHModConfig.COMMON.flightAvoidanceMaxOffset.get(), end.distanceTo(start) / 3);
			var random = new java.util.SplittableRandom(tick ^ Double.doubleToLongBits(start.x) ^ Double.doubleToLongBits(start.z));
			FlightPath reference = trace.shape == null ? null : new FlightPath(start, velocity, primary);
			double distance = reference == null ? 0 : trace.shape.sampleDistance(random);
			if (reference != null) {
				primary = trace.shape.generate(reference, start, distance, side, 0, 0, random);
				if (!opposite.isEmpty()) opposite = trace.shape.generate(new FlightPath(start, velocity, opposite), start, distance, side, 0, 0, random);
			}
			for (int i = 0; i < trace.extraCandidates; i++) {
				if (reference != null) {
					var points = trace.shape.generate(reference, start, distance, side, trace.horizontalJitter, trace.verticalJitter, random);
					extra.add(new Candidate(points, firingPosition, false));
					continue;
				}
				double angle = i * Math.PI * (3 - Math.sqrt(5));
				Vec3 shift = side.scale(Math.cos(angle) * radius).add(0, Math.sin(angle) * radius, 0);
				if (trace.horizontalJitter != 0 || trace.verticalJitter != 0) {
					shift = side.scale(random.nextDouble(-1, 1) * trace.horizontalJitter)
							.add(0, random.nextDouble(-1, 1) * trace.verticalJitter, 0);
				}
				extra.add(new Candidate(List.of(primary.get(0).add(shift), primary.get(1).add(shift), end), firingPosition, false));
			}
		}
		candidates.add(new Candidate(primary, firingPosition, true));
		candidates.addAll(extra);
		if (!opposite.isEmpty()) candidates.add(new Candidate(opposite, firingPosition, false));
		else if (primary.size() > 1) {
			var c = YHModConfig.COMMON;
			Vec3 delta = primary.get(primary.size() - 1).subtract(start).multiply(1, 0, 1);
			Vec3 side = new Vec3(-delta.z, 0, delta.x).normalize();
			if (side.dot(velocity) < 0) side = side.reverse();
			double span = Math.min(delta.length() / 3, c.flightAvoidanceMaxOffset.get());
			for (double offset : new double[]{span, span / 2, span / 4}) {
				if (offset < settings.arrivalRadius()) break;
				for (int sign : new int[]{1, -1}) {
					Vec3 shift = side.scale(offset * sign);
					var shifted = new java.util.ArrayList<Vec3>(primary.size());
					for (int i = 0; i < primary.size() - 1; i++) shifted.add(primary.get(i).add(shift));
					shifted.add(primary.get(primary.size() - 1));
					candidates.add(new Candidate(shifted, firingPosition, false));
				}
			}
		}
	}

	/** Null with a pending search means defer; null without one means use the shared terrain fallback. */
	public FlightPath advance(Vec3 position, Vec3 velocity, AABB bounds, FlightSettings settings,
			Function<AABB, String> blocked, @Nullable ToIntFunction<Vec3> visibility, Object world, long tick) {
		if (!pending()) return null;
		var c = YHModConfig.COMMON;
		if (workTick != tick) { workTick = tick; checkedThisTick = 0; }
		while (checks < c.flightAvoidanceQueryLimit.get() && (curve != null || !candidates.isEmpty())) {
			if (curve == null) {
				if (!spend(world, tick, 1)) return best == null ? null : finish(position, velocity, bounds, settings, blocked, tick);
				candidate = candidates.remove();
				if (trace != null) trace.attempted();
				Vec3 end = candidate.points().get(candidate.points().size() - 1);
				if (!openEndpoints.computeIfAbsent(end, point -> blocked.apply(body.move(point.subtract(origin))) == null)) {
					if (trace != null && candidate.primary()) trace.candidate(new FlightPath(origin, tangent, candidate.points()), end, tick);
					if (candidate.primary() && escapeHeading.lengthSqr() > 0) escapeExits(end, settings);
					if (candidate.primary()) verticalExits(end, end, true, settings, blocked, world, tick);
					continue;
				}
				curve = new FlightPath(origin, tangent, candidate.points());
				previous = origin;
				distance = closeRun = wallCost = 0;
				double speed = Math.max(settings.cruiseSpeed(), tangent.length());
				double entrySpeed = curve.speedLimit(0, settings.maxAcceleration(), settings.maxSpeed(), false, speed, tangent.length());
				// Express the loss at entry as distance covered while regaining cruise.
				cost = curve.length() + Math.max(0, speed * speed - entrySpeed * entrySpeed) / (2 * settings.maxAcceleration());
				if ((trace == null || trace.extraCandidates == 0) && best != null && cost > best.cost()) {
					curve = null;
					continue;
				}
			}
			double margin = c.flightCombatClearance.get();
			int probes = margin > 0 ? 2 : 1;
			if (checks + probes > c.flightAvoidanceQueryLimit.get()) break;
			if (!spend(world, tick, probes)) return best == null ? null : finish(position, velocity, bounds, settings, blocked, tick);
			double nextDistance = Math.min(curve.length(), distance + step(body));
			Vec3 next = curve.sample(nextDistance).position();
			AABB sweep = body.move(previous.subtract(origin)).expandTowards(next.subtract(previous));
			String hit = blocked.apply(sweep);
			if (hit != null) {
				if (trace != null && candidate.primary()) trace.candidate(curve, next, tick);
				if (candidate.primary() && hit.equals("BLOCKED_TERRAIN")) {
					if (escapeHeading.lengthSqr() > 0) escapeExits(candidate.points().get(candidate.points().size() - 1), settings);
					else bypass(next, settings);
					verticalExits(next, candidate.points().get(candidate.points().size() - 1), false, settings, blocked, world, tick);
				}
				curve = null;
				continue;
			}
			if (margin > 0 && blocked.apply(sweep.inflate(margin, 0, margin)) != null) {
				closeRun += nextDistance - distance;
				wallCost += (nextDistance - distance) * (closeRun > c.flightAvoidanceWallRun.get() ? 1 : .25);
			} else closeRun = 0;
			distance = nextDistance;
			previous = next;
			if (distance >= curve.length()) {
				// Visibility is a preference, including on intermediate anchors. Never lose the
				// only safe curve just because the other combatant is on the far side of a wall.
				double score = cost + wallCost;
				if (trace != null) trace.scored(curve);
				if (best == null || score < best.cost()) {
					int rays = candidate.points().size() * 2;
					if (visibility != null) {
						if (checks + rays <= c.flightAvoidanceQueryLimit.get() && spend(world, tick, rays)) {
							for (int i = 0; i < candidate.points().size(); i++) {
								int weight = i == candidate.points().size() - 1 && candidate.firingPosition() ? 2 : 1;
								int sight = visibility.applyAsInt(candidate.points().get(i));
								if (sight < 2) score += (3 - sight) * Math.min(settings.arrivalRadius(), settings.lookAhead() * .25) * weight;
							}
						} else if (best != null) return finish(position, velocity, bounds, settings, blocked, tick);
					}
					if (best == null || score + 1.0e-6 < best.cost()) best = new Choice(candidate, curve, score);
				}
				// A straight, fully visible primary is already the shortest way to its endpoint.
				if ((trace == null || trace.extraCandidates == 0) && candidate.primary() && score == cost && cost - origin.distanceTo(next) < 1.0e-6) break;
				curve = null;
			}
		}
		return finish(position, velocity, bounds, settings, blocked, tick);
	}

	private boolean spend(Object world, long tick, int amount) {
		// Leave room for the existing local and native searches on the same actor.
		int share = best != null ? 1 : candidate != null && candidate.primary() ? 2 : 3;
		int slice = YHModConfig.COMMON.flightAvoidanceQueriesPerTick.get() / share;
		if (checkedThisTick + amount > slice || !budget.spend(world, tick, amount, false)) return false;
		checkedThisTick += amount;
		checks += amount;
		return true;
	}

	/** Sample the obstruction, then validate each proposed bypass with the usual swept-curve budget. */
	private void verticalExits(Vec3 hit, Vec3 end, boolean blockedEnd, FlightSettings settings,
			Function<AABB, String> blocked, Object world, long tick) {
		Vec3 direction = end.subtract(origin).multiply(1, 0, 1).normalize();
		if (direction.lengthSqr() == 0) return;
		double reach = Math.min(YHModConfig.COMMON.flightAvoidanceMaxOffset.get(), Math.max(settings.lookAhead(), body.getYsize() * 2));
		if (checks + 4 > YHModConfig.COMMON.flightAvoidanceQueryLimit.get() || !spend(world, tick, 4)) return;
		// Sample just inside the hit face, so a tangentially touching box doesn't report open air.
		Vec3 inside = blockedEnd ? hit : hit.add(direction.scale(step(body)));
		AABB probe = body.move(inside.subtract(origin));
		Vec3 side = new Vec3(-direction.z, 0, direction.x).scale(reach);
		int lateralBlocks = (blocked.apply(probe.move(side)) == null ? 0 : 1)
				+ (blocked.apply(probe.move(side.reverse())) == null ? 0 : 1);
		for (int sign : new int[]{-1, 1}) {
			double offset = sign * reach;
			if (blocked.apply(probe.move(0, offset, 0)) != null) continue;
			Vec3 entry = origin.lerp(hit, .65).add(0, offset, 0);
			Vec3 exit = blockedEnd ? end.add(0, offset, 0) : hit.lerp(end, .55).add(0, offset, 0);
			List<Vec3> points = blockedEnd ? List.of(entry, exit) : List.of(entry, exit, end);
			Candidate detour = new Candidate(points, !blockedEnd && candidate.firingPosition(), false);
			if (lateralBlocks == 2) candidates.addFirst(detour);
			else candidates.addLast(detour);
		}
	}

	/** Try leaving the obstructed line early, then returning to the intended destination. */
	private void bypass(Vec3 hit, FlightSettings settings) {
		Vec3 end = candidate.points().get(candidate.points().size() - 1);
		Vec3 direction = end.subtract(origin).multiply(1, 0, 1).normalize();
		if (direction.lengthSqr() == 0) return;
		Vec3 side = new Vec3(-direction.z, 0, direction.x);
		if (side.dot(tangent) < 0) side = side.reverse();
		var c = YHModConfig.COMMON;
		double reach = Math.min(c.flightAvoidanceMaxOffset.get(), settings.lookAhead());
		double along = Math.max(0, hit.subtract(origin).dot(direction));
		Vec3 approach = origin.lerp(hit, .5);
		Vec3 exit = hit.add(direction.scale(Math.min(reach, along + settings.lookAhead())));
		for (double offset : new double[]{reach * 2, reach, reach / 2, reach / 4}) {
			if (offset < settings.arrivalRadius()) break;
			for (int sign : new int[]{1, -1}) {
				Vec3 shift = side.scale(offset * sign);
				candidates.add(new Candidate(List.of(approach.add(shift), exit.add(shift), end), candidate.firingPosition(), false));
			}
		}
	}

	/** A facade can contain the intended endpoint. Side exits need their own forward endpoints. */
	private void escapeExits(Vec3 end, FlightSettings settings) {
		var c = YHModConfig.COMMON;
		Vec3 side = new Vec3(-escapeHeading.z, 0, escapeHeading.x);
		if (tangent.dot(side) < 0) side = side.reverse();
		double forward = Math.max(settings.lookAhead(), end.subtract(origin).dot(escapeHeading));
		double width = Math.min(c.flightCombatPathHorizon.get() * .5,
				settings.lookAhead() + c.flightAvoidanceMaxOffset.get() * 2);
		double entry = Math.min(forward * .25, settings.lookAhead());
		double y = end.y - origin.y;
		for (double offset : new double[]{width * .25, width * .5, width}) {
			for (int sign : new int[]{1, -1}) {
				Vec3 bend = origin.add(side.scale(offset * sign));
				// The first anchor rounds the near corner; the second carries us along the far side.
				Vec3 first = bend.add(escapeHeading.scale(entry)).add(0, y * .5, 0);
				Vec3 exit = bend.add(escapeHeading.scale(forward)).add(0, y, 0);
				candidates.add(new Candidate(List.of(first, exit), false, false));
			}
		}
	}

	private FlightPath finish(Vec3 position, Vec3 velocity, AABB bounds, FlightSettings settings,
			Function<AABB, String> blocked, long tick) {
		Choice choice = best;
		Vec3 start = origin;
		reset();
		if (choice == null) return null;
		if (tick == startedTick && position.equals(start) && velocity.equals(tangent)) return choice.path();
		// Search may outlive its starting pose. Never follow an old path backwards to its first sample.
		if (position.distanceTo(start) > settings.lookAhead()) return null;
		var points = choice.candidate().points();
		double progress = choice.path().closest(position, 0, Math.min(choice.path().length(), settings.lookAhead() * 2));
		int first = 0;
		while (first < points.size() && choice.path().end(first) <= progress) first++;
		if (points.size() - first < 2) return null;
		FlightPath joined = new FlightPath(position, velocity, points.subList(first, points.size()));
		Vec3 last = position;
		double horizon = Math.min(joined.length(), FlightAvoidance.validationHorizon(settings, velocity));
		for (double s = 0; s < horizon;) {
			s = Math.min(horizon, s + step(bounds));
			Vec3 point = joined.sample(s).position();
			if (blocked.apply(bounds.move(last.subtract(position)).expandTowards(point.subtract(last))) != null) return null;
			last = point;
		}
		return joined;
	}

	private static double step(AABB bounds) {
		return Math.max(.5, Math.min(bounds.getXsize(), bounds.getZsize()) * .5);
	}
}
