package dev.xkmc.youkaishomecoming.content.entity.flight;

import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Shared server-side local guidance for NPC combat/routes and native player routes.
 * The caller remains the sole motion writer and owner of authored waypoint receipts.
 */
public final class FlightAvoidance {

	public record NativeRoute(List<Vec3> points, boolean reachesGoal) { }
	@FunctionalInterface public interface Fallback { NativeRoute plan(Vec3 destination, int nodes); }
	private final FlightPlanningBudget budget = new FlightPlanningBudget();
	private FlightLocalPlanner search;
	private FlightFollower follower;
	private FlightCombatTrace trace;
	public void trace(FlightCombatTrace value) { trace = value; }
	public void rejectGuidance(Vec3 position, long tick) {
		if (trace != null) trace.rejected(traceLine(position), tick);
	}
	private List<Vec3> turns = List.of();
	private Vec3 destination, focus, searchGoal;
	private Vec3 wallDirection = Vec3.ZERO;
	private FlightPath fitting;
	private double fitScale, fitDistance;
	private Vec3 fitPrevious;
	private long lastPlan = Long.MIN_VALUE / 2, nextComfortCheck;
	private int nextBudget, lastBudget, turn;
	private boolean completed, partial, refiningNative, rounding, combatSidestep;
	private String status = "NONE", acceptedStatus = "NONE";

	public FlightCombatPlanner combatPlanner() { return new FlightCombatPlanner(budget); }

	public void reset() {
		search = null; follower = null; fitting = null; turns = List.of();
		destination = focus = searchGoal = null;
		wallDirection = Vec3.ZERO;
		lastPlan = Long.MIN_VALUE / 2;
		nextComfortCheck = 0;
		nextBudget = lastBudget = turn = 0;
		completed = partial = refiningNative = combatSidestep = false; status = acceptedStatus = "NONE";
	}

	public void invalidate() {
		search = null; follower = null; fitting = null; turns = List.of();
		completed = refiningNative = combatSidestep = false;
		status = "INVALIDATED";
	}
	/** Preserve the side of a facade across successive local combat legs. */
	public void finishCombatLeg() {
		Vec3 continuation = combatSidestep ? wallDirection : Vec3.ZERO;
		reset();
		wallDirection = continuation;
	}
	public boolean completed() { return completed; }
	public boolean partial() { return partial; }
	public void nextLeg() { invalidate(); }
	public boolean hasCurve() { return follower != null; }
	public boolean hasGuidance() { return follower != null || fitting != null || !turns.isEmpty(); }

	List<Vec3> traceLine(Vec3 position) {
		if (follower != null) return follower.traceCurve();
		if (fitting != null || turn >= turns.size()) return List.of();
		var points = new ArrayList<Vec3>();
		points.add(position);
		points.addAll(turns.subList(turn, Math.min(turn + 32, turns.size())));
		return points;
	}

	List<Vec3> traceWaypoints() {
		if (follower != null) return follower.traceWaypoints();
		return fitting != null || turn >= turns.size() ? List.of()
				: turns.subList(turn, Math.min(turn + 32, turns.size()));
	}
	public Vec3 focus() { return focus; }
	public String status() { return status; }
	public int lastBudget() { return lastBudget; }

	/** A pending search may be cancelled after terrain opens; an accepted detour stays committed. */
	public boolean canResume(FlightFollower guide, Vec3 position, AABB body, FlightSettings settings,
			Function<AABB, String> blocked) {
		if (hasGuidance()) return false;
		double clearance = YHModConfig.COMMON.flightAvoidanceClearance.get();
		return clearSegment(position, guide.guidancePosition(settings.lookAhead()), body.inflate(clearance, 0, clearance), blocked);
	}

	/** Exact safety is mandatory; comfort is throttled and only examines horizontal clearance. */
	public String obstruction(FlightFollower guide, Vec3 position, Vec3 velocity, AABB body,
			FlightSettings settings, Function<AABB, String> blocked, Object world, long tick, boolean comfort) {
		double horizon = validationHorizon(settings, velocity);
		double step = Math.max(.25, Math.min(body.getXsize(), body.getZsize()) * .5);
		boolean measure = comfort && tick >= nextComfortCheck;
		if (measure) nextComfortCheck = tick + YHModConfig.COMMON.flightCombatObstacleRetryTicks.get();
		double run = 0;
		Vec3 previous = position;
		for (double s = 0; ; s = Math.min(horizon, s + step)) {
			// A committed detour must also observe the leg beyond its next turn: a closed
			// door there must invalidate the cache while corner retirement correctly waits.
			Vec3 next = guide == follower ? guide.lookAheadPosition(s) : guide.guidancePosition(s);
			AABB sweep = body.move(previous.subtract(position)).expandTowards(next.subtract(previous));
			String reason = blocked.apply(sweep);
			if (reason != null) return reason;
			if (measure && budget.spend(world, tick, 1, false)) {
				if (blocked.apply(sweep.inflate(YHModConfig.COMMON.flightAvoidanceClearance.get(), 0,
						YHModConfig.COMMON.flightAvoidanceClearance.get())) != null) run += next.distanceTo(previous);
				else run = 0;
				if (run > YHModConfig.COMMON.flightAvoidanceWallRun.get()) return "BLOCKED_CLEARANCE";
			}
			previous = next;
			if (s >= horizon) return null;
		}
	}

	/** Look beyond the turn target and allow time to replace a route that just became blocked. */
	public static double validationHorizon(FlightSettings settings, Vec3 velocity) {
		double brakingHorizon = settings.lookAhead() + velocity.lengthSqr() / (2 * settings.maxAcceleration());
		return Math.min(YHModConfig.COMMON.flightCombatPathHorizon.get(), Math.max(brakingHorizon, settings.lookAhead() * 2.5));
	}

	/** Null means search/wait safely. Once accepted, keep the route until completion or invalidation. */
	public Vec3 steer(Vec3 position, Vec3 velocity, AABB body, Vec3 goal, FlightSettings settings,
			Function<AABB, String> blocked, Object world, long tick, Fallback fallback) {
		return steer(position, velocity, body, goal, settings, blocked, world, tick, false, fallback);
	}

	public Vec3 steer(Vec3 position, Vec3 velocity, AABB body, Vec3 goal, FlightSettings settings,
			Function<AABB, String> blocked, Object world, long tick, boolean freeCombat, Fallback fallback) {
		var c = YHModConfig.COMMON;
		if (!combatSidestep && destination != null && destination.distanceTo(goal) > c.flightCombatReplanDistance.get()) reset();
		if (completed) return Vec3.ZERO;
		if (follower == null && turns.isEmpty() && fitting == null) {
			if (search == null) {
				if (tick - lastPlan < c.flightCombatObstacleRetryTicks.get()) return null;
				lastPlan = tick;
				destination = goal;
				Vec3 delta = goal.subtract(position);
				Vec3 local = delta.length() > c.flightCombatPathHorizon.get()
						? position.add(delta.normalize().scale(c.flightCombatPathHorizon.get())) : goal;
				searchGoal = goal;
				if (freeCombat && wallDirection.lengthSqr() > 0 && !clearSegment(position, local, body,
						box -> budget.spend(world, tick, 1, false) ? blocked.apply(box) : "WAITING_BUDGET")) {
					Vec3 exit = wallExit(position, velocity, local, body, settings, blocked, world, tick);
					combatSidestep = !exit.equals(local);
					local = searchGoal = exit;
				} else if (freeCombat && "BLOCKED_TERRAIN".equals(blocked.apply(body.move(local.subtract(position))))) {
					Vec3 open = !local.equals(goal) ? openHorizonPoint(position, local, body, blocked, world, tick) : local;
					if (open.equals(local)) {
						open = wallExit(position, velocity, local, body, settings, blocked, world, tick);
						combatSidestep = !open.equals(local);
					}
					local = searchGoal = open;
				}
				search = new FlightLocalPlanner(position, local, body, box -> blocked.apply(box) == null, budget, world);
			}
			search.advance(tick);
			status = "SEARCHING";
			if (!search.finished()) return null;
			List<Vec3> points = search.result();
			if (points.isEmpty() && !refiningNative && freeCombat && !combatSidestep
					&& facesBroadWall(position, searchGoal, body, blocked, world, tick)) {
				Vec3 exit = wallExit(position, velocity, searchGoal, body, settings, blocked, world, tick);
				if (!exit.equals(searchGoal)) {
					combatSidestep = true;
					points = List.of(exit);
				}
			}
			if (points.isEmpty() && !refiningNative) {
				int maximum = Math.max(c.flightCombatSearchNodes.get(), c.flightCombatSearchMaxNodes.get());
				int nodes = Math.min(c.flightAvoidanceWorldBudget.get(), Math.max(c.flightCombatSearchNodes.get(), Math.min(maximum, nextBudget)));
				if (!budget.spend(world, tick, nodes, true)) { status = "WAITING_BUDGET"; return null; }
				lastBudget = nodes;
				NativeRoute nativeRoute = fallback.plan(searchGoal, nodes);
				points = nativeRoute.points();
				// Native solvers can return only the start node. That is no executable progress.
				if (points.stream().allMatch(point -> point.distanceToSqr(position) < .04)) points = List.of();
				status = points.isEmpty() ? "NO_PATH" : nativeRoute.reachesGoal() ? "REACHABLE" : "PARTIAL";
				partial = !nativeRoute.reachesGoal();
				if (partial || points.isEmpty()) nextBudget = Math.min(maximum, nodes * 2);
				if (!points.isEmpty()) {
					search = new FlightLocalPlanner(position, points.get(points.size() - 1), body,
							box -> blocked.apply(box) == null, budget, world);
					search.refineOnly(points);
					refiningNative = true;
					status = "REFINING";
					return null;
				}
			} else if (!refiningNative) { status = "LOCAL_REPAIR"; partial = false; }
			else status = partial ? "PARTIAL" : "REACHABLE";
			acceptedStatus = status;
			refiningNative = false;
			search = null;
			if (points.isEmpty()) { combatSidestep = false; lastPlan = tick; return null; }
			// Search spans ticks. The actor can pass the first bend before its route arrives.
			// Join a forward leg only if the entire current body can sweep directly to it.
			if (freeCombat && points.size() > 1 && velocity.horizontalDistanceSqr() > 0) {
				Vec3 heading = velocity.multiply(1, 0, 1);
				int join = 0;
				while (join + 1 < points.size() && points.get(join).subtract(position).dot(heading) < 0) {
					join++;
				}
				Vec3 delta = points.get(join).subtract(position);
				if (join > 0 && delta.dot(heading) >= 0 && budget.spend(world, tick, 1, false)
						&& blocked.apply(body.expandTowards(delta)) == null) points = points.subList(join, points.size());
			}
			turns = points; turn = 0;
			rounding = turns.size() > 1;
			fitScale = 1;
			fitDistance = 0;
			fitPrevious = position;
			// A long sideways leg must not inherit a length-scaled tangent into the facade.
			// The motion controller still applies real inertia and bounded acceleration.
			Vec3 tangent = combatSidestep ? Vec3.ZERO : velocity;
			fitting = rounding ? FlightPath.roundedDetour(position, tangent, turns, fitScale,
					c.flightAvoidanceClearance.get(), c.flightAvoidanceMaxOffset.get())
					: new FlightPath(position, tangent, turns, fitScale);
		}
		if (fitting != null && !fit(position, velocity, body, blocked, world, tick, freeCombat, settings)) return null;
		double radius = Math.min(settings.arrivalRadius(), Math.min(body.getXsize(), body.getZsize()) * .25);
		if (follower != null) {
			var local = new FlightSettings(settings.cruiseSpeed(), settings.maxSpeed(), settings.maxAcceleration(),
					settings.lookAhead(), radius, settings.targetDistance(), 0, settings.facing());
			Vec3 desired = follower.desiredVelocity(position, velocity, local, null, Vec3.ZERO,
					next -> clearSegment(position, next, body, blocked),
					next -> canBrake(next.subtract(position), local.maxAcceleration(), body, blocked));
			// A retained tight corner must converge without shooting past it into a floor/frame.
			double distance = position.distanceTo(follower.nextWaypoint());
			if (desired.length() > distance) desired = desired.normalize().scale(distance);
			if (follower.completed()) { completed = true; status = "COMPLETED"; return Vec3.ZERO; }
			if (obstruction(follower, position, velocity, body, local, blocked, world, tick, false) != null) {
				rejectGuidance(position, tick);
				invalidate();
				lastPlan = tick - c.flightCombatObstacleRetryTicks.get();
				// Keep a collision-checked short step while the longer detour is rebuilt.
				if (!freeCombat && desired.lengthSqr() > 1.0e-8 && clearSegment(position, position.add(desired), body, blocked)) return desired;
				return null;
			}
			focus = follower.lookAheadPosition(c.actorChunkAheadBlocks.get());
			return desired;
		}
		// A safe polyline remains usable if all smooth curves cut a tight doorway corner.
		while (turn < turns.size() && position.distanceTo(turns.get(turn)) < radius
				&& (turn + 1 == turns.size() || clearSegment(position, turns.get(turn + 1), body, blocked))) turn++;
		if (turn >= turns.size()) { completed = true; status = "COMPLETED"; return Vec3.ZERO; }
		focus = turns.get(turn);
		Vec3 delta = focus.subtract(position);
		if (!clearSegment(position, focus, body, blocked)) { rejectGuidance(position, tick); invalidate(); return null; }
		return delta.normalize().scale(Math.min(delta.length(), Math.min(settings.cruiseSpeed(), Math.sqrt(2 * settings.maxAcceleration() * delta.length()))));
	}

	/** Avoid handing a wide facade to the native search as a straight-ahead partial route. */
	private boolean facesBroadWall(Vec3 position, Vec3 goal, AABB body, Function<AABB, String> blocked,
			Object world, long tick) {
		Vec3 delta = goal.subtract(position).multiply(1, 0, 1);
		Vec3 heading = delta.normalize();
		double width = YHModConfig.COMMON.flightAvoidanceMaxOffset.get();
		if (width <= 0 || delta.lengthSqr() < 1e-8) return false;
		Vec3 side = new Vec3(-heading.z, 0, heading.x).scale(width);
		double distance = Math.min(delta.length(), YHModConfig.COMMON.flightCombatPathHorizon.get());
		double slope = (goal.y - position.y) / delta.length();
		for (double s = 1; s <= distance; s++) {
			if (!budget.spend(world, tick, 1, false)) return false;
			AABB probe = body.move(heading.scale(s).add(0, slope * s, 0));
			String reason = blocked.apply(probe);
			if (reason == null) continue;
			return reason.equals("BLOCKED_TERRAIN") && budget.spend(world, tick, 2, false)
					&& "BLOCKED_TERRAIN".equals(blocked.apply(probe.move(side)))
					&& "BLOCKED_TERRAIN".equals(blocked.apply(probe.move(side.reverse())));
		}
		return false;
	}

	/** A combat target behind a building facade is a direction, not a required waypoint. */
	private Vec3 wallExit(Vec3 position, Vec3 velocity, Vec3 goal, AABB body, FlightSettings settings,
			Function<AABB, String> blocked, Object world, long tick) {
		Vec3 heading = goal.subtract(position).multiply(1, 0, 1).normalize();
		if (heading.lengthSqr() < 1.0e-8) return goal;
		Vec3 side = new Vec3(-heading.z, 0, heading.x);
		if (side.dot(wallDirection.lengthSqr() > 0 ? wallDirection : velocity) < 0) side = side.reverse();
		var c = YHModConfig.COMMON;
		double span = Math.min(c.flightCombatPathHorizon.get(), Math.max(validationHorizon(settings, velocity),
				settings.lookAhead() + c.flightAvoidanceMaxOffset.get() * 2));
		double margin = c.flightAvoidanceClearance.get();
		Function<AABB, String> probe = box -> budget.spend(world, tick, 1, false)
				? blocked.apply(box) : "WAITING_BUDGET";
		AABB comfort = body.inflate(margin, 0, margin);
		boolean squeezed = "BLOCKED_TERRAIN".equals(probe.apply(comfort));
		Vec3 best = goal;
		double bestProgress = 0;
		for (Vec3 lateral : new Vec3[]{side, side.reverse()}) {
			for (double forward : new double[]{.5, 0, -.5}) {
				Vec3 direction = lateral.add(heading.scale(forward)).normalize();
				for (double distance = span; distance >= Math.min(span, settings.lookAhead()); distance *= .5) {
					Vec3 point = position.add(direction.scale(distance)).add(0, Math.min(0, goal.y - position.y), 0);
					double progress = point.subtract(position).dot(lateral);
					double score = progress + point.subtract(position).dot(heading);
					if (score <= bestProgress) break;
					// If we already start next to the wall, allow an exact-safe step away
					// before requiring the normal comfort envelope for the rest of the leg.
					Vec3 entry = squeezed ? position.lerp(point, Math.min(.5, settings.lookAhead() / distance)) : position;
					if ((!squeezed || clearSegment(position, entry, body, probe))
							&& clearSegment(entry, point, comfort, probe)) {
						best = point;
						bestProgress = score;
						break;
					}
				}
			}
			if (!best.equals(goal)) {
				wallDirection = lateral;
				break;
			}
		}
		return best;
	}

	/** A truncated combat leg should end in a street, not inside the building across it. */
	private Vec3 openHorizonPoint(Vec3 position, Vec3 local, AABB body, Function<AABB, String> blocked, Object world, long tick) {
		var c = YHModConfig.COMMON;
		Vec3 delta = local.subtract(position);
		Vec3 lateral = new Vec3(-delta.z, 0, delta.x).normalize();
		if (lateral.lengthSqr() < 1.0e-8) return local;
		double clearance = c.flightAvoidanceClearance.get();
		Vec3 narrow = null;
		for (int offset = 1; offset <= c.flightAvoidanceMaxOffset.get(); offset++) {
			for (int sign : new int[]{-1, 1}) {
				if (!budget.spend(world, tick, 2, false)) return narrow == null ? local : narrow;
				Vec3 shifted = delta.add(lateral.scale(sign * offset));
				Vec3 candidate = position.add(shifted.normalize().scale(delta.length()));
				AABB endpoint = body.move(candidate.subtract(position));
				if (blocked.apply(endpoint.inflate(clearance, 0, clearance)) == null) return candidate;
				if (narrow == null && blocked.apply(endpoint) == null) narrow = candidate;
			}
		}
		return narrow == null ? local : narrow;
	}

	/** Include this tick's motion, then each remaining step under maximum braking. */
	public static boolean canBrake(Vec3 motion, double acceleration, AABB body, Function<AABB, String> blocked) {
		double speed = motion.length();
		double ticks = Math.ceil(speed / acceleration);
		double distance = ticks * (speed - acceleration * (ticks - 1) / 2);
		return blocked.apply(body.expandTowards(motion.normalize().scale(distance))) == null;
	}

	/** Fit validation also resumes across ticks. Every issued motion still has a live collision gate. */
	private boolean fit(Vec3 position, Vec3 velocity, AABB body, Function<AABB, String> blocked, Object world, long tick,
			boolean freeCombat, FlightSettings settings) {
		double step = Math.max(.25, Math.min(body.getXsize(), body.getZsize()) * .5);
		double clearance = YHModConfig.COMMON.flightAvoidanceClearance.get();
		while (fitting != null) {
			if (!budget.spend(world, tick, 1, false)) { status = "FITTING"; return false; }
			double nextDistance = Math.min(fitting.length(), fitDistance + step);
			Vec3 next = fitting.sample(nextDistance).position();
			AABB sweep = body.move(fitPrevious.subtract(position)).expandTowards(next.subtract(fitPrevious));
			// The curve may start or end next to a wall. Require room for the rounded
			// interior, without rejecting the only way out or an exact final destination.
			AABB tested = rounding && fitDistance >= clearance * 2 && nextDistance <= fitting.length() - clearance * 2
					? sweep.inflate(clearance * .75, 0, clearance * .75) : sweep;
			if (blocked.apply(tested) != null) {
				fitScale *= .5;
				if (rounding && fitScale < .5) {
					rounding = false;
					fitScale = 1;
				}
				if (fitScale < 1.0 / 32) { fitting = null; status = acceptedStatus; return true; }
				fitting = rounding ? FlightPath.roundedDetour(position, Vec3.ZERO, turns, fitScale, clearance,
						YHModConfig.COMMON.flightAvoidanceMaxOffset.get())
						: new FlightPath(position, fitScale == 1 && !combatSidestep ? velocity : Vec3.ZERO, turns, fitScale);
				fitDistance = 0; fitPrevious = position;
				continue;
			}
			fitDistance = nextDistance; fitPrevious = next;
			if (fitDistance >= fitting.length()) {
				follower = new FlightFollower(fitting, position, FlightFollower.Pacing.ROUTE, false);
				if (freeCombat && !follower.joinValidatedDetour(position, settings.lookAhead(), body.getXsize() * .5,
						point -> blocked.apply(body.expandTowards(point.subtract(position))) == null)) {
					rejectGuidance(position, tick);
					invalidate();
					lastPlan = tick - YHModConfig.COMMON.flightCombatObstacleRetryTicks.get();
					return false;
				}
				fitting = null;
				status = acceptedStatus;
			}
		}
		return true;
	}

	public static boolean clearSegment(Vec3 from, Vec3 to, AABB body, Function<AABB, String> blocked) {
		Vec3 origin = new Vec3((body.minX + body.maxX) * .5, body.minY, (body.minZ + body.maxZ) * .5);
		double step = Math.max(.25, Math.min(body.getXsize(), body.getZsize()) * .5);
		int count = Math.max(1, (int) Math.ceil(from.distanceTo(to) / step));
		Vec3 previous = from;
		for (int i = 1; i <= count; i++) {
			Vec3 next = from.lerp(to, (double) i / count);
			if (blocked.apply(body.move(previous.subtract(origin)).expandTowards(next.subtract(previous))) != null) return false;
			previous = next;
		}
		return true;
	}
}
