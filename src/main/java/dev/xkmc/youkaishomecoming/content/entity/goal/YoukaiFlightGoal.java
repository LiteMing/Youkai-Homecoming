package dev.xkmc.youkaishomecoming.content.entity.goal;

import com.google.gson.JsonObject;
import dev.xkmc.youkaishomecoming.content.entity.flight.FlightFollower;
import dev.xkmc.youkaishomecoming.content.entity.flight.FlightPath;
import dev.xkmc.youkaishomecoming.content.entity.flight.FlightRouteRequest;
import dev.xkmc.youkaishomecoming.content.entity.flight.FlightSettings;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiAttackGoal;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** One movement writer for native combat and explicitly submitted, continuous flight routes. */
public class YoukaiFlightGoal extends YoukaiAttackGoal<YoukaiEntity> {

	@Nullable private FlightRouteRequest request;
	@Nullable private FlightFollower follower;
	@Nullable private Level routeLevel;
	@Nullable private UUID plannedTarget;
	private Vec3 plannedTargetPosition = Vec3.ZERO;
	private int lastPlanTick = Integer.MIN_VALUE / 2;
	private int replanTicks;
	private boolean running, movementUpdated, wasFlying, hadNoGravity;
	private boolean spellSuspended;
	private final CompanionFlightPlanner obstaclePlanner = new CompanionFlightPlanner();
	@Nullable private FlightFollower obstacleFollower;
	@Nullable private Vec3 obstacleFocus;
	private boolean avoidingTerrain;
	private long lastObstaclePlan = Long.MIN_VALUE / 2;
	private int obstacleSearchBudget, lastObstacleSearchBudget;
	private String obstaclePathStatus = "NONE";
	@Nullable private UUID observedTarget;
	private Vec3 observedPosition = Vec3.ZERO, targetVelocity = Vec3.ZERO;
	private long observedTick;
	protected FlightSettings settings;
	private String owner = "", routeStatus = "NONE", movementStatus = "IDLE";
	private int reachedWaypoints, waypointCount;

	public YoukaiFlightGoal(YoukaiEntity entity) { super(entity); }

	public boolean hasRoute() { return request != null; }

	/** Called by the explicit API only. A live route cannot be replaced by another owner. */
	public boolean activate(String requestedOwner, FlightRouteRequest route) {
		if (request != null && !owner.equals(requestedOwner)) return false;
		if (!ready()) return false;
		if (!route.dimension().equals(youkai.level().dimension().location()))
			throw new IllegalArgumentException("Flight route must use the actor's current dimension");
		for (Vec3 point : route.waypoints()) {
			AABB box = youkai.getBoundingBox().move(point.subtract(youkai.position()));
			if (!withinBounds(box)) throw new IllegalArgumentException("Flight waypoint outside world or build bounds");
		}
		// Parse, geometry and validation all precede the first state write.
		// Grounded walking/gravity residuals are not an airborne path tangent: a tiny
		// downward velocity can bend a long entry below the floor and block takeoff.
		// Preserve actual momentum for move()'s acceleration; only the geometry starts
		// toward the entry. Airborne route changes retain their existing tangent.
		Vec3 pathVelocity = youkai.onGround() ? Vec3.ZERO : youkai.getDeltaMovement();
		var next = new FlightFollower(new FlightPath(youkai.position(), pathVelocity, route.waypoints()),
				youkai.position(), FlightFollower.Pacing.ROUTE);
		request = route;
		owner = requestedOwner;
		routeLevel = youkai.level();
		settings = route.settings();
		follower = next;
		reachedWaypoints = 0;
		waypointCount = route.waypoints().size();
		routeStatus = "PENDING";
		resetPursuit();
		youkai.resetFlightDodge();
		refreshChunkLease();
		return true;
	}

	public void refreshChunkLease() {
		var chunks = youkai.actorChunkLeases();
		if (request != null && chunks != null) chunks.requestRoute(owner, avoidingTerrain && obstacleFocus != null ? obstacleFocus
				: follower == null ? request.waypoints().get(0) : follower.lookAheadPosition(YHModConfig.COMMON.actorChunkAheadBlocks.get()));
	}

	public boolean cancel(String requestedOwner) {
		if (request == null || !owner.equals(requestedOwner)) return false;
		finishRoute("CANCELLED");
		return true;
	}

	public String statusJson() {
		checkLifecycle();
		var obj = new JsonObject();
		obj.addProperty("mode", request != null ? "ROUTE" : running ? "COMBAT" : "IDLE");
		obj.addProperty("controlling", ownsMovement());
		obj.addProperty("movement_status", movementStatus);
		// The last explicit receipt survives a return to automatic combat.
		obj.addProperty("owner", owner);
		obj.addProperty("route_status", routeStatus);
		obj.addProperty("reached_waypoints", reachedWaypoints);
		obj.addProperty("waypoint_count", waypointCount);
		obj.addProperty("avoidance_path_status", obstaclePathStatus);
		obj.addProperty("avoidance_active", avoidingTerrain);
		obj.addProperty("avoidance_curve", obstacleFollower != null);
		obj.addProperty("avoidance_search_budget", lastObstacleSearchBudget);
		if (youkai.actorChunkLeases() != null) obj.add("chunk_lease", youkai.actorChunkLeases().status(owner));
		return obj.toString();
	}

	public boolean ownsMovement() { return running && ready() && (request == null || routeLevel == youkai.level()); }

	protected boolean ready() {
		return !youkai.level().isClientSide() && youkai.isAlive() && !youkai.isRemoved() && !youkai.isNoAi() && !youkai.isBeaten();
	}

	@Override
	public boolean canUse() {
		checkLifecycle();
		return ready() && (request != null || !youkai.hasAvailableCompanionFlight() && combatTarget() != null);
	}

	/** Also called outside the selector so pending/no-AI requests cannot silently reactivate later. */
	public void checkLifecycle() {
		boolean invalid = !ready() || request != null && routeLevel != youkai.level();
		if (request != null && invalid) {
			finishRoute(youkai.isBeaten() || !youkai.isAlive() ? "DEFEATED"
					: routeLevel != youkai.level() ? "DIMENSION_CHANGED" : "INTERRUPTED");
		}
		// NoAI skips the selector itself, so merely waiting for canContinueToUse is insufficient.
		if (running && invalid) youkai.stopFlightGoal();
	}

	@Override
	public boolean canContinueToUse() {
		return canUse() && (request == null || routeLevel == youkai.level());
	}

	@Override
	public void start() {
		wasFlying = youkai.isFlying();
		hadNoGravity = youkai.isNoGravity();
		super.start();
		youkai.resetFlightDodge();
		running = true;
		movementStatus = "ACTIVE";
	}

	@Override
	public void stop() {
		if (!running) return;
		youkai.resetFlightDodge();
		if (request != null) finishRoute(youkai.isBeaten() || !youkai.isAlive() ? "DEFEATED"
				: routeLevel != youkai.level() ? "DIMENSION_CHANGED" : "INTERRUPTED");
		running = false;
		follower = null;
		spellSuspended = false;
		plannedTarget = null;
		resetPursuit();
		movementStatus = "IDLE";
		youkai.getNavigation().stop();
		if (!youkai.isBeaten() && !youkai.isSpellMovementControlled()) youkai.setDeltaMovement(Vec3.ZERO);
		super.stop();
		if (!youkai.isBeaten()) {
			if (wasFlying) youkai.setFlying();
			youkai.setNoGravity(hadNoGravity);
		}
	}

	public void removed() {
		youkai.resetFlightDodge();
		if (request != null) finishRoute(!youkai.isAlive() || youkai.isBeaten() ? "DEFEATED" : "REMOVED");
		running = false;
		follower = null;
		spellSuspended = false;
		movementStatus = "REMOVED";
		resetPursuit();
	}

	@Override
	public void tick() {
		movementUpdated = false;
		// Retain the existing cooldowns, melee and shooting. Only movement is overridden.
		super.tick();
		if (!movementUpdated) updateFlight();
		youkai.setAggressive(youkai.getTarget() != null);
		if (!youkai.isSpellMovementControlled()) applyFacing();
	}

	private void applyFacing() {
		LivingEntity target = settings != null && settings.facing() == FlightSettings.Facing.TRAVEL ? null : combatTarget();
		Vec3 direction = target == null ? youkai.getDeltaMovement() : target.getEyePosition().subtract(youkai.getEyePosition());
		if (direction.lengthSqr() < 1.0e-8) return; // A stationary actor retains its last meaningful facing.
		float yaw = direction.horizontalDistanceSqr() < 1.0e-8 ? youkai.getYRot()
				: (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
		float pitch = (float) -Math.toDegrees(Math.atan2(direction.y, direction.horizontalDistance()));
		yaw = Mth.approachDegrees(youkai.getYRot(), yaw, 10);
		pitch = Mth.approachDegrees(youkai.getXRot(), pitch, 10);
		youkai.setYRot(yaw);
		youkai.setYHeadRot(yaw);
		youkai.setYBodyRot(yaw);
		youkai.setXRot(pitch);
		// Keep the later LookControl and BodyRotationControl ticks on the same facing.
		Vec3 look = youkai.getEyePosition().add(Vec3.directionFromRotation(pitch, yaw).scale(16));
		youkai.getLookControl().setLookAt(look.x, look.y, look.z, 360, 360);
	}

	@Override
	protected boolean applyMovementController(LivingEntity target, boolean sight, double distSqr) {
		updateFlight();
		// Zero velocity is still an owned command. Never fall through to vanilla chase navigation.
		return true;
	}

	private void updateFlight() {
		movementUpdated = true;
		youkai.setFlying();
		youkai.getNavigation().stop();
		youkai.getMoveControl().setWantedPosition(youkai.getX(), youkai.getY(), youkai.getZ(), 0);
		youkai.setSpeed(0);
		youkai.setXxa(0);
		youkai.setYya(0);
		youkai.setZza(0);
		if (youkai.isSpellMovementControlled()) {
			if (follower != null) follower.rebase(youkai.position());
			spellSuspended = true;
			movementStatus = "YIELDING_SPELL";
			if (request != null) routeStatus = "YIELDING_SPELL";
			return;
		}
		if (spellSuspended) {
			if (follower != null) follower.rebase(youkai.position());
			// A spell may have teleported the actor; rebuild local steering from the real pose.
			obstacleFollower = null;
			obstacleFocus = null;
			obstaclePlanner.replanNow();
			lastObstaclePlan = Long.MIN_VALUE / 2;
			spellSuspended = false;
		}
		LivingEntity target = combatTarget();
		if (request == null) {
			settings = combatSettings();
			if (target == null) return;
			if (checksTerrainCollision()) observeTarget(target);
			if (avoidingTerrain && clearSegment(youkai.position(), combatDestination(target))) {
				avoidingTerrain = false;
				obstaclePlanner.reset();
				obstacleFollower = null;
				obstacleFocus = null;
				follower = null;
				lastPlanTick = Integer.MIN_VALUE / 2;
			}
			var c = YHModConfig.COMMON;
			int elapsed = youkai.tickCount - lastPlanTick;
			boolean targetChanged = !target.getUUID().equals(plannedTarget)
					|| target.position().distanceTo(plannedTargetPosition) > c.flightCombatReplanDistance.get();
			if (!avoidingTerrain && (targetChanged || elapsed >= replanTicks
					|| (follower == null || follower.completed()) && elapsed >= 5)) {
				youkai.resetFlightDodge();
				lastPlanTick = youkai.tickCount;
				replanTicks = combatReplanTicks();
				plannedTarget = target.getUUID();
				plannedTargetPosition = target.position();
				FlightPath path = planCombat(target);
				follower = path == null ? null : new FlightFollower(path, youkai.position(), FlightFollower.Pacing.COMBAT);
			}
		}
		if (request == null && checksTerrainCollision() && (avoidingTerrain || follower == null)) {
			avoidingTerrain = true;
			Vec3 desired = avoidTerrain(combatDestination(target), target);
			if (desired == null) { hold("BLOCKED_ROUTE"); return; }
			move(desired);
			return;
		}
		if (follower == null) { hold("BLOCKED_ROUTE"); return; }
		Vec3 desired = follower.desiredVelocity(youkai.position(), youkai.getDeltaMovement(), settings,
				target == null ? null : target.position(), request == null && checksTerrainCollision() ? targetVelocity : Vec3.ZERO);
		if (request != null) {
			reachedWaypoints = follower.reached();
			routeStatus = "ACTIVE";
			if (follower.completed()) {
				finishRoute("COMPLETED");
				youkai.setDeltaMovement(Vec3.ZERO);
				movementStatus = "COMPLETED";
				return;
			}
		}
		// Both modes use the same local planner. The authored follower alone owns waypoint receipts.
		if (checksTerrainCollision()) {
			String body = blockedReason(youkai.getBoundingBox());
			if (body != null && !body.equals("BLOCKED_TERRAIN")) { hold(body); return; }
			String obstruction = obstructionAhead(follower);
			if (!avoidingTerrain && obstruction != null && !obstruction.equals("BLOCKED_TERRAIN")) { hold(obstruction); return; }
			if (avoidingTerrain && request != null && obstruction == null) {
				avoidingTerrain = false;
				obstaclePlanner.reset();
				obstacleFollower = null;
				obstacleFocus = null;
			}
			if (!avoidingTerrain && obstruction != null) {
				avoidingTerrain = true;
			}
			if (avoidingTerrain) {
				Vec3 destination = request == null ? combatDestination(target) : follower.nextWaypoint();
				Vec3 detour = avoidTerrain(destination, target);
				if (detour == null) { hold(request == null ? "BLOCKED_ROUTE" : "BLOCKED_TERRAIN"); return; }
				move(detour);
				return;
			}
		}
		if (request == null && usesDodgeAdvice()) desired = youkai.suggestFlightDodge(desired);
		move(desired);
	}

	private void move(Vec3 desired) {
		if (desired.length() > settings.maxSpeed()) desired = desired.normalize().scale(settings.maxSpeed());
		Vec3 velocity = constrainVelocity(FlightFollower.accelerate(youkai.getDeltaMovement(), desired, settings.maxAcceleration()));
		String blocked = blockedReason(youkai.getBoundingBox().expandTowards(velocity));
		if (blocked != null) {
			if (checksTerrainCollision() && blocked.equals("BLOCKED_TERRAIN")) {
				avoidingTerrain = true;
				if (request == null) follower = null;
				obstacleFollower = null;
				obstaclePlanner.invalidate(youkai.tickCount);
			}
			hold(blocked);
			return;
		}
		youkai.setDeltaMovement(velocity);
		youkai.hasImpulse = true;
		movementStatus = avoidingTerrain ? "AVOIDING_TERRAIN" : "ACTIVE";
	}

	private void resetPursuit() {
		obstaclePlanner.reset();
		obstacleFollower = null;
		obstacleFocus = null;
		avoidingTerrain = false;
		lastObstaclePlan = Long.MIN_VALUE / 2;
		obstacleSearchBudget = lastObstacleSearchBudget = 0;
		obstaclePathStatus = "NONE";
		observedTarget = null;
		targetVelocity = Vec3.ZERO;
	}

	private void observeTarget(LivingEntity target) {
		long tick = youkai.level().getGameTime();
		boolean same = target.getUUID().equals(observedTarget);
		if (same && tick == observedTick) return;
		Vec3 velocity = same && tick > observedTick ? target.position().subtract(observedPosition).scale(1.0 / (tick - observedTick))
				: target.getDeltaMovement();
		// A teleport is a new observation, not a request for an impossible interception speed.
		targetVelocity = velocity.length() > YHModConfig.COMMON.flightCombatMaxSpeed.get() ? Vec3.ZERO : velocity;
		if (!same) { obstaclePlanner.reset(); obstacleFollower = null; obstacleFocus = null; avoidingTerrain = false; lastObstaclePlan = Long.MIN_VALUE / 2; }
		observedTarget = target.getUUID();
		observedPosition = target.position();
		observedTick = tick;
	}

	private Vec3 combatDestination(LivingEntity target) {
		Vec3 center = target.position().add(targetVelocity.scale(YHModConfig.COMMON.flightCombatPredictionTicks.get()));
		Vec3 away = youkai.position().subtract(target.position()).multiply(1, 0, 1).normalize();
		if (away.lengthSqr() < 1e-8) away = new Vec3(1, 0, 0);
		double height = Math.min(settings.targetDistance(), Math.max(-settings.targetDistance(), YHModConfig.COMMON.flightCombatHeight.get()));
		return center.add(away.scale(Math.sqrt(settings.targetDistance() * settings.targetDistance() - height * height))).add(0, height, 0);
	}

	@Nullable
	private Vec3 avoidTerrain(Vec3 destination, @Nullable LivingEntity target) {
		var c = YHModConfig.COMMON;
		var point = new CompanionFlightMath.Point(destination.x, destination.y, destination.z);
		if (youkai.tickCount - lastObstaclePlan >= c.flightCombatObstacleRetryTicks.get()
				&& obstaclePlanner.shouldPlan(point, youkai.tickCount, c.flightCombatObstacleRetryTicks.get())) {
			lastObstaclePlan = youkai.tickCount;
			int maximum = Math.max(c.flightCombatSearchNodes.get(), c.flightCombatSearchMaxNodes.get());
			obstacleSearchBudget = Math.max(c.flightCombatSearchNodes.get(), Math.min(maximum, obstacleSearchBudget));
			lastObstacleSearchBudget = obstacleSearchBudget;
			boolean found = obstaclePlanner.plan(youkai.fltNav, youkai, point, youkai.tickCount, c.flightCombatObstacleRetryTicks.get(),
					obstacleSearchBudget, c.flightCombatPathHorizon.get());
			obstacleFollower = null;
			if (found) {
				List<Vec3> corners = obstaclePlanner.remainingWaypoints(youkai, this::clearSegment);
				if (!corners.isEmpty()) {
					// Native nodes are safe; a spline between them is not necessarily safe.
					// Shrinking tangents reduces corner cutting without changing those nodes.
					for (double scale = 1; scale >= 1.0 / 32; scale *= .5) {
						var curve = new FlightPath(youkai.position(), youkai.getDeltaMovement(), corners, scale);
						if (!safePath(curve, curve.length())) continue;
						obstacleFollower = new FlightFollower(curve, youkai.position(), FlightFollower.Pacing.ROUTE);
						break;
					}
				}
			}
			obstaclePathStatus = !found ? "NO_PATH" : obstaclePlanner.reachesGoal() ? "REACHABLE" : "PARTIAL";
			// A partial result is useful, but repeated searches must not keep hitting the same budget ceiling.
			if (!obstaclePlanner.reachesGoal()) obstacleSearchBudget = Math.min(maximum, obstacleSearchBudget * 2);
		}
		if (obstacleFollower != null) {
			double speed = settings.cruiseSpeed();
			if (request == null && target != null) {
				speed = Math.min(settings.maxSpeed(), speed + targetVelocity.length()
						+ settings.distanceSpeedFactor() * Math.max(0, youkai.distanceTo(target) - settings.targetDistance()));
			}
			// A gameplay arrival sphere may be metres wide. It cannot retire a tight detour corner.
			var local = new FlightSettings(speed, settings.maxSpeed(), settings.maxAcceleration(), settings.lookAhead(),
					Math.min(settings.arrivalRadius(), youkai.getBbWidth() * .5), settings.targetDistance(),
					request == null ? 0 : settings.distanceSpeedFactor(), settings.facing());
			Vec3 desired = obstacleFollower.desiredVelocity(youkai.position(), youkai.getDeltaMovement(), local,
					request == null || target == null ? null : target.position());
			if (!obstacleFollower.completed() && obstructionAhead(obstacleFollower) == null) {
				obstacleFocus = obstacleFollower.lookAheadPosition(c.actorChunkAheadBlocks.get());
				return desired;
			}
			obstacleFollower = null;
		}
		Vec3 waypoint = obstaclePlanner.waypoint(youkai, this::clearSegment);
		if (waypoint == null) { obstaclePlanner.invalidate(youkai.tickCount); return null; }
		obstacleFocus = waypoint;
		Vec3 delta = waypoint.subtract(youkai.position());
		double speed = settings.cruiseSpeed();
		if (target != null) speed = request == null ? speed + targetVelocity.length()
				+ settings.distanceSpeedFactor() * Math.max(0, youkai.distanceTo(target) - settings.targetDistance())
				: Math.max(speed, FlightFollower.pacingSpeed(speed, settings.targetDistance(), settings.distanceSpeedFactor(),
					youkai.position().subtract(target.position()), delta.normalize()));
		// Detour turn points are collision-checked straight segments, not a spline cutting a corner.
		speed = Math.min(Math.min(settings.maxSpeed(), speed), Math.sqrt(2 * settings.maxAcceleration() * delta.length()));
		return delta.normalize().scale(speed);
	}

	private boolean clearSegment(Vec3 from, Vec3 to) {
		return blockedReason(youkai.getBoundingBox().move(from.subtract(youkai.position())).expandTowards(to.subtract(from))) == null;
	}

	private void hold(String reason) {
		youkai.setDeltaMovement(Vec3.ZERO);
		youkai.hasImpulse = true;
		movementStatus = reason;
		if (request != null) routeStatus = reason;
	}

	private void finishRoute(String status) {
		if (youkai.actorChunkLeases() != null) youkai.actorChunkLeases().releaseRoute(owner);
		request = null;
		routeLevel = null;
		routeStatus = status;
		follower = null;
		plannedTarget = null;
		resetPursuit();
		lastPlanTick = Integer.MIN_VALUE / 2;
	}

	@Nullable
	protected LivingEntity combatTarget() {
		LivingEntity target = youkai.getTarget();
		if (validTarget(target)) return target;
		// Temporary target invulnerability must not make a combatant land between attack windows.
		List<LivingEntity> tracked = youkai.targets.getTargets();
		return tracked.stream().filter(this::validTarget).findFirst().orElse(null);
	}

	private boolean validTarget(@Nullable LivingEntity target) {
		return target != null && target.isAlive() && !target.isRemoved() && target.level() == youkai.level();
	}

	protected FlightSettings combatSettings() {
		var base = FlightSettings.defaults();
		var c = YHModConfig.COMMON;
		double max = c.flightCombatMaxSpeed.get();
		return new FlightSettings(Math.min(base.cruiseSpeed(), max), max, c.flightCombatMaxAcceleration.get(), base.lookAhead(),
				base.arrivalRadius(), c.flightCombatTargetDistance.get(), c.flightCombatDistanceSpeedFactor.get(), base.facing());
	}

	protected int combatReplanTicks() { return YHModConfig.COMMON.flightCombatReplanTicks.get(); }

	protected boolean usesDodgeAdvice() { return true; }

	protected boolean checksTerrainCollision() { return true; }

	protected Vec3 constrainVelocity(Vec3 velocity) { return velocity; }

	@Nullable
	protected FlightPath planCombat(LivingEntity target) {
		var c = YHModConfig.COMMON;
		if (youkai.distanceTo(target) > 2 * settings.targetDistance() || targetVelocity.length() > settings.cruiseSpeed()) {
			Vec3 delta = combatDestination(target).subtract(youkai.position());
			var pursuit = new FlightPath(youkai.position(), youkai.getDeltaMovement(),
					List.of(youkai.position().add(delta.scale(1.0 / 3)), youkai.position().add(delta.scale(2.0 / 3)), youkai.position().add(delta)));
			return safePath(pursuit) ? pursuit : null;
		}
		double height = Math.max(-settings.targetDistance(), Math.min(settings.targetDistance(), c.flightCombatHeight.get()));
		double radius = Math.sqrt(Math.max(0, settings.targetDistance() * settings.targetDistance() - height * height));
		Vec3 radial = youkai.position().subtract(target.position()).multiply(1, 0, 1).normalize();
		if (radial.lengthSqr() < 1.0e-8) radial = new Vec3(1, 0, 0);
		// A bounded candidate search, not a world/chunk-loading pathfinding service.
		for (int attempt = 0; attempt < 8; attempt++) {
			double angle = Math.toRadians(c.flightCombatTurnAngle.get())
					* (0.5 + youkai.getRandom().nextDouble() * 0.5) * (youkai.getRandom().nextBoolean() ? 1 : -1);
			var points = new ArrayList<Vec3>();
			for (int i = 1; i <= 3; i++) {
				double t = angle * i / 3;
				Vec3 offset = new Vec3(radial.x * Math.cos(t) - radial.z * Math.sin(t), 0,
						radial.x * Math.sin(t) + radial.z * Math.cos(t)).scale(radius);
				points.add(target.position().add(offset).add(0, height, 0));
			}
			var path = new FlightPath(youkai.position(), youkai.getDeltaMovement(), points);
			if (safePath(path)) return path;
		}
		return null;
	}

	private boolean safePath(FlightPath path) {
		double horizon = Math.min(path.length(), settings.lookAhead() + youkai.getDeltaMovement().lengthSqr() / (2 * settings.maxAcceleration()));
		return safePath(path, horizon);
	}

	private boolean safePath(FlightPath path, double horizon) {
		Vec3 previous = youkai.position();
		for (double s = Math.min(horizon, Math.max(youkai.getBbWidth(), .5)); ; s = Math.min(horizon, s + Math.max(youkai.getBbWidth(), .5))) {
			Vec3 next = path.sample(s).position();
			if (!clearSegment(previous, next)) return false;
			previous = next;
			if (s >= horizon) return true;
		}
	}

	@Nullable
	private String obstructionAhead(FlightFollower guide) {
		double horizon = settings.lookAhead() + youkai.getDeltaMovement().lengthSqr() / (2 * settings.maxAcceleration());
		Vec3 previous = youkai.position();
		for (double s = 0; ; s = Math.min(horizon, s + Math.max(youkai.getBbWidth(), .5))) {
			Vec3 next = guide.guidancePosition(s);
			String reason = blockedReason(youkai.getBoundingBox().move(previous.subtract(youkai.position())).expandTowards(next.subtract(previous)));
			if (reason != null) return reason;
			previous = next;
			if (s >= horizon) return null;
		}
	}

	private boolean withinBounds(AABB box) {
		return box.minY >= youkai.level().getMinBuildHeight() && box.maxY <= youkai.level().getMaxBuildHeight()
				&& youkai.level().getWorldBorder().isWithinBounds(box);
	}

	@Nullable
	private String blockedReason(AABB box) {
		if (!withinBounds(box)) return "OUT_OF_BOUNDS";
		if (!(youkai.level() instanceof ServerLevel level)) return "UNLOADED";
		for (int x = ((int) Math.floor(box.minX)) >> 4; x <= ((int) Math.floor(box.maxX)) >> 4; x++) {
			for (int z = ((int) Math.floor(box.minZ)) >> 4; z <= ((int) Math.floor(box.maxZ)) >> 4; z++) {
				if (!level.hasChunk(x, z) || !level.isPositionEntityTicking(new BlockPos(x << 4, (int) box.minY, z << 4)))
					return "UNLOADED";
			}
		}
		return !checksTerrainCollision() || level.noCollision(youkai, box) ? null : "BLOCKED_TERRAIN";
	}
}
