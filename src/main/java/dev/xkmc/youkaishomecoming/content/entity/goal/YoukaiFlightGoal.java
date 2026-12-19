package dev.xkmc.youkaishomecoming.content.entity.goal;

import com.google.gson.JsonObject;
import dev.xkmc.youkaishomecoming.content.entity.flight.FlightCombatPlanner;
import dev.xkmc.youkaishomecoming.content.entity.flight.FlightCombatTrace;
import dev.xkmc.youkaishomecoming.content.entity.flight.FlightFollower;
import dev.xkmc.youkaishomecoming.content.entity.flight.FlightMotion;
import dev.xkmc.youkaishomecoming.content.entity.flight.FlightAvoidance;
import dev.xkmc.youkaishomecoming.content.entity.flight.FlightPath;
import dev.xkmc.youkaishomecoming.content.entity.flight.FlightRouteRequest;
import dev.xkmc.youkaishomecoming.content.entity.flight.FlightSettings;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiAttackGoal;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** One movement writer for native combat and explicitly submitted, continuous flight routes. */
public class YoukaiFlightGoal extends YoukaiAttackGoal<YoukaiEntity> {

	private final boolean automaticCombat;
	@Nullable private FlightRouteRequest request;
	@Nullable private FlightFollower follower, interimGuide;
	private long interimTick = Long.MIN_VALUE;
	@Nullable private Level routeLevel;
	@Nullable private UUID plannedTarget;
	private Vec3 plannedTargetPosition = Vec3.ZERO;
	private int lastPlanTick = Integer.MIN_VALUE / 2;
	private int replanTicks;
	private boolean running, movementUpdated, wasFlying, hadNoGravity;
	private boolean spellSuspended;
	private final CompanionFlightPlanner obstaclePlanner = new CompanionFlightPlanner();
	private final FlightAvoidance avoidance = new FlightAvoidance();
	private final FlightCombatPlanner combatPlanner = avoidance.combatPlanner();
	private boolean avoidingTerrain;
	private int lastRetreatPressureTick;
	private CombatIntent intent = CombatIntent.ORBIT;

	private enum CombatIntent { PURSUE, ORBIT, RETREAT }
	@Nullable private UUID observedTarget;
	@Nullable private UUID combatAltitudeTarget;
	private double combatAltitude;
	private boolean climbingForClearance;
	private boolean clearanceAscentComplete;
	private double combatClearanceAltitude;
	private double retreatAltitude;
	private Vec3 retreatHeading = Vec3.ZERO;
	private Vec3 observedPosition = Vec3.ZERO, targetVelocity = Vec3.ZERO;
	private long observedTick;
	protected FlightSettings settings;
	private String owner = "", routeStatus = "NONE", movementStatus = "IDLE";
	private int reachedWaypoints, waypointCount;
	@Nullable private FlightCombatTrace trace;

	public void startTrace(ServerPlayer observer, int seconds, int extraCandidates, double horizontalJitter, double verticalJitter, @Nullable FlightCombatTrace.RouteShape shape) {
		stopTrace();
		trace = new FlightCombatTrace(observer, youkai, seconds, extraCandidates, horizontalJitter, verticalJitter);
		trace.shape = shape;
		combatPlanner.trace(trace);
		avoidance.trace(trace);
		youkai.flightDodgeDebug(true);
	}

	public boolean stopTrace() {
		if (trace == null) return false;
		trace.stop(youkai);
		combatPlanner.trace(null);
		avoidance.trace(null);
		youkai.flightDodgeDebug(false);
		trace = null;
		return true;
	}

	public boolean isTracing() { return trace != null; }

	public void traceTick(Vec3 before) {
		if (trace == null) return;
		if (trace.expired(youkai)) { stopTrace(); return; }
		trace.recordPosition(youkai.position());
		if (!trace.due(youkai)) return;
		LivingEntity target = combatTarget();
		boolean freeCombat = request == null && target != null && settings != null && running;
		Vec3 position = youkai.position();
		double wantedY = freeCombat ? clearanceTarget(target) : position.y;
		String floor = freeCombat ? clearanceProbe(position.add(0, -Math.max(2, settings.arrivalRadius()), 0)) : "N/A";
		String ceiling = freeCombat && wantedY > position.y ? clearanceProbe(new Vec3(position.x, wantedY, position.z)) : "N/A";
		Vec3 destination = freeCombat ? combatDestination(target) : follower == null ? null : follower.nextWaypoint();
		trace.sample(youkai, target, before, request != null ? "ROUTE" : running ? intent.name() : "IDLE",
				movementStatus, climbingForClearance, clearanceAscentComplete, wantedY, combatClearanceAltitude,
				floor, ceiling, destination, combatPlanner.pending(), avoidance, avoidingTerrain,
				spellSuspended ? null : interimTick == youkai.level().getGameTime() ? interimGuide : avoidingTerrain ? null : follower, spellSuspended, settings == null ? 0 : settings.lookAhead());
	}

	private String clearanceProbe(Vec3 to) {
		Vec3 delta = to.subtract(youkai.position());
		return blockedReason(youkai.getBoundingBox().expandTowards(delta));
	}

	public YoukaiFlightGoal(YoukaiEntity entity) { this(entity, true); }

	public YoukaiFlightGoal(YoukaiEntity entity, boolean automaticCombat) {
		super(entity);
		this.automaticCombat = automaticCombat;
	}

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
		if (request != null && chunks != null) chunks.requestRoute(owner, avoidingTerrain && avoidance.focus() != null ? avoidance.focus()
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
		obj.addProperty("avoidance_path_status", avoidance.status());
		obj.addProperty("avoidance_active", avoidingTerrain);
		obj.addProperty("avoidance_curve", avoidance.hasCurve());
		obj.addProperty("avoidance_search_budget", avoidance.lastBudget());
		if (youkai.actorChunkLeases() != null) obj.add("chunk_lease", youkai.actorChunkLeases().status(owner));
		return obj.toString();
	}

	public boolean ownsMovement() { return running && ready() && (request == null || routeLevel == youkai.level()); }

	protected boolean ready() {
		return !youkai.level().isClientSide() && youkai.isAlive() && !youkai.isRemoved() && !youkai.isNoAi()
				&& !youkai.isBeaten() && !youkai.isSleeping();
	}

	private boolean automaticCombatEnabled() {
		if (!automaticCombat) return false;
		return !(youkai instanceof dev.xkmc.youkaishomecoming.content.entity.youkai.GeneralYoukaiEntity general
				&& general.usesLegacyCombatAi());
	}

	@Override
	public boolean canUse() {
		checkLifecycle();
		return ready() && (request != null || automaticCombatEnabled() && !youkai.hasAvailableCompanionFlight() && combatTarget() != null);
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
		stopTrace();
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
		if (trace != null) trace.beginMovement();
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
			avoidance.reset();
			obstaclePlanner.reset();
			combatPlanner.reset();
			if (request == null) { follower = null; avoidingTerrain = false; }
			spellSuspended = false;
		}
		LivingEntity target = combatTarget();
		String combatObstruction = null;
		if (request == null) {
			settings = combatSettings();
			if (target == null) return;
			if (checksTerrainCollision()) combatObstruction = updateCombatPlan(target);
			else {
				int elapsed = youkai.tickCount - lastPlanTick;
				if (targetMoved(target) || elapsed >= replanTicks || (follower == null || follower.completed()) && elapsed >= 5) {
					rememberPlan(target);
					FlightPath path = planCombat(target);
					follower = path == null ? null : new FlightFollower(path, youkai.position(), FlightFollower.Pacing.COMBAT);
				}
			}
		}
		if (trace != null) trace.obstruction = combatObstruction;
		if (request == null && checksTerrainCollision() && (avoidingTerrain || follower == null)) {
			avoidingTerrain = true;
			Vec3 destination = combatDestination(target);
			Vec3 desired = avoidTerrain(destination, target);
			if (desired == null) { waitForAvoidance("BLOCKED_ROUTE", destination); return; }
			move(desired);
			return;
		}
		if (follower == null) { hold("BLOCKED_ROUTE"); return; }
		boolean freeCombat = request == null && checksTerrainCollision();
		Vec3 desired = freeCombat
				? follower.desiredVelocity(youkai.position(), youkai.getDeltaMovement(), combatPace(target), null,
						targetVelocity, next -> clearSegment(youkai.position(), next))
				: follower.desiredVelocity(youkai.position(), youkai.getDeltaMovement(), settings,
						target == null ? null : target.position());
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
			String obstruction = freeCombat ? combatObstruction : obstructionAhead(follower);
			if (trace != null) trace.obstruction = obstruction;
			if (!avoidingTerrain && obstruction != null && !obstruction.equals("BLOCKED_TERRAIN") && !obstruction.equals("BLOCKED_CLEARANCE")) { hold(obstruction); return; }
			if (avoidingTerrain && obstruction == null && avoidance.canResume(follower, youkai.position(), youkai.getBoundingBox(), settings, this::blockedReason)) {
				avoidingTerrain = false; avoidance.reset(); obstaclePlanner.reset();
			}
			if (!avoidingTerrain && obstruction != null) {
				if (trace != null) trace.rejected(follower, youkai.level().getGameTime());
				avoidingTerrain = true;
			}
			if (avoidingTerrain) {
				Vec3 destination = request == null ? combatDestination(target) : follower.nextWaypoint();
				Vec3 detour = avoidTerrain(destination, target);
				if (detour == null) { waitForAvoidance(request == null ? "BLOCKED_ROUTE" : "BLOCKED_TERRAIN", destination); return; }
				move(detour);
				return;
			}
		}
		move(desired);
	}

	private void move(Vec3 desired) {
		// Keep the verified guide as a fallback if altitude tracking would cut a corner.
		Vec3 independent = null;
		LivingEntity target = request == null && checksTerrainCollision() ? combatTarget() : null;
		if (target != null && combatAltitudeTarget == null && desired.lengthSqr() > 1.e-8) {
			double heightError = (climbingForClearance ? combatClearanceAltitude : target.getY() + combatHeight(target)) - youkai.getY();
			if (Math.abs(heightError) > settings.arrivalRadius() && (desired.y * heightError >= 0 || !avoidingTerrain)) {
				Vec3 current = youkai.getDeltaMovement();
				double acceleration = settings.maxAcceleration();
				double vertical = Math.copySign(Math.min(settings.cruiseSpeed(), Math.sqrt(2 * acceleration * Math.abs(heightError))), heightError);
				double verticalBudget = acceleration / Math.sqrt(2);
				double dy = Mth.clamp(vertical - current.y, -verticalBudget, verticalBudget);
				double horizontalBudget = Math.sqrt(acceleration * acceleration - dy * dy);
				Vec3 horizontal = FlightFollower.accelerate(current.multiply(1, 0, 1), desired.multiply(1, 0, 1), horizontalBudget);
				Vec3 candidate = constrainVelocity(horizontal.add(0, current.y + dy, 0));
				if (brakeClear(candidate, 0)) independent = candidate;
			}
		}
		if (request == null && usesDodgeAdvice() && desired.lengthSqr() > 1e-10) {
			Vec3 dodge = youkai.suggestFlightDodge(desired);
			boolean accepted = desired.equals(dodge) || !checksTerrainCollision() || brakeClear(
					FlightFollower.accelerate(youkai.getDeltaMovement(), dodge, settings.maxAcceleration()), 0);
			if (trace != null) trace.dodge(desired, dodge, accepted, youkai.flightDodgeDebug(true));
			if (accepted && !desired.equals(dodge)) { desired = dodge; independent = null; }
		}
		boolean anticipateBraking = checksTerrainCollision() && !avoidingTerrain;
		var step = independent != null ? new FlightMotion.Step(independent, null) : FlightMotion.step(youkai.getDeltaMovement(), desired, settings, youkai.getBoundingBox(),
				this::blockedReason, this::constrainVelocity, anticipateBraking);
		if (trace != null) trace.motion(desired, step.velocity(), step.blocked());
		if (step.blocked() != null) {
			if (checksTerrainCollision() && step.blocked().equals("BLOCKED_TERRAIN")) {
				if (trace != null) {
					if (avoidingTerrain) avoidance.rejectGuidance(youkai.position(), youkai.level().getGameTime());
					else trace.rejected(follower, youkai.level().getGameTime());
				}
				avoidingTerrain = true;
				if (request == null) follower = null;
				avoidance.invalidate();
				obstaclePlanner.invalidate(youkai.tickCount);
			}
			if (step.velocity().lengthSqr() < 1.0e-8) { hold(step.blocked()); return; }
		}
		youkai.setDeltaMovement(step.velocity());
		youkai.hasImpulse = true;
		movementStatus = avoidingTerrain ? "AVOIDING_TERRAIN" : "ACTIVE";
	}

	private void resetPursuit() {
		interimGuide = null;
		combatPlanner.reset();
		obstaclePlanner.reset();
		avoidance.reset();
		avoidingTerrain = false;
		intent = CombatIntent.ORBIT;
		climbingForClearance = false;
		clearanceAscentComplete = false;
		retreatHeading = Vec3.ZERO;
		observedTarget = null;
		combatAltitudeTarget = null;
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
		if (isMutualCombat(target)) {
			// Both actors chasing target Y + height is positive feedback. Sample an
			// encounter altitude once; do not feed either actor's climb into the other.
			if (!target.getUUID().equals(combatAltitudeTarget)) {
				combatAltitudeTarget = target.getUUID();
				combatAltitude = (youkai.getY() + target.getY()) * .5;
			}
			targetVelocity = targetVelocity.multiply(1, 0, 1);
		} else combatAltitudeTarget = null;
		if (!same) {
			obstaclePlanner.reset(); avoidance.reset(); combatPlanner.reset();
			avoidingTerrain = false; climbingForClearance = false;
			clearanceAscentComplete = false; retreatHeading = Vec3.ZERO;
		}
		observedTarget = target.getUUID();
		observedPosition = target.position();
		observedTick = tick;
	}

	private boolean isMutualCombat(LivingEntity target) {
		if (!(target instanceof YoukaiEntity other)) return false;
		YoukaiFlightGoal goal = other.flightGoal();
		return goal != null && goal.request == null && goal.ready()
				&& !other.hasAvailableCompanionFlight() && goal.combatTarget() == youkai;
	}

	private double configuredCombatHeight() {
		return Math.max(-settings.targetDistance(), Math.min(settings.targetDistance(), YHModConfig.COMMON.flightCombatHeight.get()));
	}

	private double combatHeight(LivingEntity target) {
		return target.getUUID().equals(combatAltitudeTarget)
				? Math.max(-settings.targetDistance(), Math.min(settings.targetDistance(), combatAltitude - target.getY()))
				: configuredCombatHeight();
	}

	private boolean updateGroundClearance(LivingEntity target) {
		if (combatAltitudeTarget != null) {
			boolean changed = climbingForClearance || clearanceAscentComplete;
			climbingForClearance = false;
			clearanceAscentComplete = false;
			return changed;
		}
		double desired = clearanceTarget(target);
		boolean active = climbingForClearance;
		boolean changed = false;
		if (active) {
			if (Math.abs(desired - combatClearanceAltitude) > settings.arrivalRadius()) {
				combatClearanceAltitude = desired;
				changed = true;
			}
			if (youkai.getY() >= combatClearanceAltitude - .75) {
				climbingForClearance = false;
				clearanceAscentComplete = true;
				changed = true;
			}
		} else if (youkai.getY() < desired - 1 && nearGround()
				&& (!clearanceAscentComplete || youkai.onGround()
				|| youkai.getY() < target.getY() + combatHeight(target) - settings.arrivalRadius())
				&& clearanceProbe(new Vec3(youkai.getX(), desired, youkai.getZ())) == null) {
			climbingForClearance = true;
			clearanceAscentComplete = false;
			combatClearanceAltitude = desired;
			changed = true;
		}
		return changed;
	}

	private boolean nearGround() {
		if (youkai.onGround()) return true;
		AABB probe = youkai.getBoundingBox().expandTowards(0, -Math.max(2, settings.arrivalRadius()), 0);
		String reason = blockedReason(probe);
		return "BLOCKED_TERRAIN".equals(reason) || "OUT_OF_BOUNDS".equals(reason) && probe.minY < youkai.level().getMinBuildHeight();
	}

	private double clearanceTarget(LivingEntity target) {
		return Math.min(target.getY() + Math.max(8, settings.arrivalRadius() * 2),
				youkai.level().getMaxBuildHeight() - youkai.getBoundingBox().getYsize());
	}

	private CombatIntent combatIntent(LivingEntity target) {
		double radius = combatRadius();
		double distance = youkai.position().subtract(target.position()).horizontalDistance();
		double predicted = youkai.position().subtract(target.position().add(targetVelocity.scale(
				YHModConfig.COMMON.flightCombatPredictionTicks.get()))).horizontalDistance();
		double band = Math.min(settings.lookAhead(), radius * .25);
		if (distance < radius - band || predicted < radius - band) return CombatIntent.RETREAT;
		if (intent == CombatIntent.RETREAT && (predicted < radius || predicted <= radius + band
				&& targetVelocity.dot(awayFrom(target)) > 0)) return intent;
		if (distance > radius + band || predicted > radius + band) return CombatIntent.PURSUE;
		if (intent == CombatIntent.PURSUE && predicted > radius) return intent;
		return CombatIntent.ORBIT;
	}

	private double combatRadius() {
		double height = configuredCombatHeight();
		return Math.sqrt(Math.max(0, settings.targetDistance() * settings.targetDistance() - height * height));
	}

	private Vec3 combatDestination(LivingEntity target) { return combatDestination(target, intent); }

	private Vec3 combatDestination(LivingEntity target, CombatIntent mode) {
		Vec3 center = target.position().add(targetVelocity.multiply(1, 0, 1).scale(YHModConfig.COMMON.flightCombatPredictionTicks.get()));
		Vec3 away = awayFrom(target);
		double height = combatHeight(target);
		Vec3 spacing = center.add(away.scale(combatRadius())).add(0, height, 0);
		if (climbingForClearance && spacing.y < combatClearanceAltitude)
			spacing = spacing.add(0, combatClearanceAltitude - spacing.y, 0);
		if (mode == CombatIntent.ORBIT) {
			Vec3 tangent = new Vec3(-away.z, 0, away.x);
			if (tangent.dot(youkai.getDeltaMovement()) < 0) tangent = tangent.reverse();
			return spacing.add(tangent.scale(FlightAvoidance.validationHorizon(settings, youkai.getDeltaMovement())));
		}
		if (mode == CombatIntent.PURSUE) return spacing;
		if (combatAltitudeTarget != null || retreatHeading.lengthSqr() == 0) {
			double advance = Math.max(settings.lookAhead(), spacing.subtract(youkai.position()).dot(away));
			return youkai.position().add(away.scale(advance)).add(0, spacing.y - youkai.getY(), 0);
		}
		double advance = Math.max(YHModConfig.COMMON.flightCombatPathHorizon.get(),
				spacing.subtract(youkai.position()).dot(retreatHeading));
		double endY = spacing.y;
		return youkai.position().add(retreatHeading.scale(advance)).add(0, endY - youkai.getY(), 0);
	}

	private Vec3 awayFrom(LivingEntity target) {
		Vec3 away = youkai.position().subtract(target.position()).multiply(1, 0, 1).normalize();
		return away.lengthSqr() < 1e-8 ? new Vec3(1, 0, 0) : away;
	}

	private boolean escaping() { return intent == CombatIntent.RETREAT && combatAltitudeTarget == null && retreatHeading.lengthSqr() > 0; }

	private String blockedCombatRoute(AABB box) {
		// Keep the fallback within the retreat altitude while allowing braking room.
		if (escaping()) {
			double up = Math.max(0, youkai.getDeltaMovement().y);
			double targetAltitude = climbingForClearance ? combatClearanceAltitude : retreatAltitude;
			double limit = Math.max(targetAltitude,
					youkai.getY() + up * up / (2 * settings.maxAcceleration()));
			if (box.maxY - youkai.getBoundingBox().getYsize() > limit + 1.0e-6) return "OUT_OF_BOUNDS";
		}
		return blockedReason(box);
	}
	private FlightSettings combatPace(LivingEntity target) {
		Vec3 radial = youkai.position().subtract(target.position()).multiply(1, 0, 1);
		double spacingError = radial.length() - combatRadius();
		double follow = targetVelocity.dot(radial.normalize()) - settings.distanceSpeedFactor() * spacingError;
		double adjustment = switch (intent) {
			case RETREAT -> follow;
			case PURSUE -> targetVelocity.length() + settings.distanceSpeedFactor() * Math.max(0, youkai.distanceTo(target) - settings.targetDistance());
			case ORBIT -> targetVelocity.horizontalDistance();
		};
		double speed = Math.min(settings.maxSpeed(), settings.cruiseSpeed() + Math.max(0, adjustment));
		return new FlightSettings(speed, settings.maxSpeed(), settings.maxAcceleration(), settings.lookAhead(),
				settings.arrivalRadius(), settings.targetDistance(), 0, settings.facing());
	}

	@Nullable
	private Vec3 avoidTerrain(Vec3 destination, @Nullable LivingEntity target) {
		var local = request == null && target != null ? combatPace(target) : settings;
		Vec3 desired = avoidance.steer(youkai.position(), youkai.getDeltaMovement(), youkai.getBoundingBox(), destination,
				local, request == null ? this::blockedCombatRoute : this::blockedReason,
				youkai.level(), youkai.level().getGameTime(), request == null, (goal, nodes) -> {
			var c = YHModConfig.COMMON;
			boolean found = obstaclePlanner.plan(youkai.fltNav, youkai,
					new CompanionFlightMath.Point(goal.x, goal.y, goal.z), youkai.tickCount,
					c.flightCombatObstacleRetryTicks.get(), nodes, c.flightCombatPathHorizon.get());
			return new FlightAvoidance.NativeRoute(found ? obstaclePlanner.remainingWaypoints(youkai, this::clearSegment) : List.of(),
					obstaclePlanner.reachesGoal());
		});
		if (avoidance.completed() && avoidance.partial()) {
			avoidance.nextLeg(); obstaclePlanner.replanNow();
		} else if (avoidance.completed()) {
			avoidingTerrain = false;
			if (request == null) avoidance.finishCombatLeg(); else avoidance.reset();
			obstaclePlanner.reset();
			if (request == null) { follower = null; lastPlanTick = Integer.MIN_VALUE / 2; }
		}
		return desired;
	}

	private boolean clearSegment(Vec3 from, Vec3 to) {
		return FlightAvoidance.clearSegment(from, to, youkai.getBoundingBox(), this::blockedReason);
	}

	private boolean brakeClear(Vec3 motion, double clearance) {
		return FlightAvoidance.canBrake(motion, settings.maxAcceleration(),
				youkai.getBoundingBox().inflate(clearance, 0, clearance), this::blockedReason);
	}

	private void waitForAvoidance(String reason, Vec3 destination) {
		String status = avoidance.status();
		boolean planning = combatPlanner.pending() || status.equals("SEARCHING") || status.equals("FITTING")
				|| status.equals("REFINING") || status.equals("WAITING_BUDGET");
		Vec3 current = youkai.getDeltaMovement();
		Vec3 position = youkai.position();
		long tick = youkai.level().getGameTime();
		if (request == null && planning && current.dot(destination.subtract(position)) > 0
				&& brakeClear(current, YHModConfig.COMMON.flightAvoidanceClearance.get())) {
			Vec3 end = interimGuide == null || interimTick != tick - 1 ? null : interimGuide.nextWaypoint();
			if (end == null || end.distanceTo(position) <= settings.lookAhead() || end.subtract(position).dot(current) <= 0) {
				double span = Math.min(position.distanceTo(destination), FlightAvoidance.validationHorizon(settings, current));
				Vec3 heading = current.normalize().add(destination.subtract(position).normalize()).normalize();
				end = position.add(heading.scale(span));
				if (!clearSegment(position, end)) end = position.add(current.normalize().scale(span));
				interimGuide = new FlightFollower(new FlightPath(position, Vec3.ZERO, List.of(end)), position, FlightFollower.Pacing.ROUTE, false);
			}
			if (clearSegment(position, end)) {
				Vec3 desired = interimGuide.desiredVelocity(position, current, settings, null);
				if (!interimGuide.completed() && brakeClear(FlightFollower.accelerate(current, desired, settings.maxAcceleration()), 0)) {
					interimTick = tick;
					move(desired);
					return;
				}
			}
		}
		interimGuide = null;
		var step = FlightMotion.step(current, Vec3.ZERO, settings, youkai.getBoundingBox(),
				this::blockedReason, this::constrainVelocity, false);
		if (trace != null) trace.motion(Vec3.ZERO, step.velocity(), step.blocked());
		if (step.blocked() != null && step.velocity().lengthSqr() < 1.0e-8) { hold(step.blocked()); return; }
		youkai.setDeltaMovement(step.velocity());
		youkai.hasImpulse = true;
		movementStatus = planning ? "PLANNING_ROUTE" : reason;
		if (request != null) routeStatus = movementStatus;
	}

	private void hold(String reason) {
		if (trace != null) trace.hold(reason);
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

	private boolean targetMoved(LivingEntity target) {
		// Retreat keeps its chosen exit while the pursuer shadows it. Intent changes,
		// clearance changes, obstructions and approaching the end still trigger planning.
		if (escaping() && target.getUUID().equals(plannedTarget)) return false;
		return !target.getUUID().equals(plannedTarget)
				|| target.position().distanceTo(plannedTargetPosition) > YHModConfig.COMMON.flightCombatReplanDistance.get();
	}

	private void rememberPlan(LivingEntity target) {
		lastPlanTick = youkai.tickCount;
		replanTicks = combatReplanTicks();
		plannedTarget = target.getUUID();
		plannedTargetPosition = target.position();
		youkai.resetFlightDodge();
	}

	private String updateCombatPlan(LivingEntity target) {
		observeTarget(target);
		CombatIntent next = combatIntent(target);
		// A tree can briefly make the pursuer move sideways. Confirm loss of pressure
		// over the existing prediction window before discarding the escape corridor.
		if (next == CombatIntent.RETREAT) lastRetreatPressureTick = youkai.tickCount;
		else if (intent == CombatIntent.RETREAT && target.getUUID().equals(plannedTarget)
				&& youkai.tickCount - lastRetreatPressureTick < YHModConfig.COMMON.flightCombatPredictionTicks.get()) {
			next = CombatIntent.RETREAT;
		}
		boolean clearanceChanged = updateGroundClearance(target);
		boolean enteringRetreat = next == CombatIntent.RETREAT && combatAltitudeTarget == null
				&& (retreatHeading.lengthSqr() == 0 || next != intent);
		boolean redirect = false;
		if (next == CombatIntent.RETREAT && combatAltitudeTarget == null) {
			retreatAltitude = target.getY() + combatHeight(target);
			Vec3 away = awayFrom(target);
			if (enteringRetreat) {
				retreatHeading = away;
			} else if (retreatHeading.dot(away) < 0
					&& youkai.distanceTo(target) < settings.arrivalRadius() * 2) {
				// Keep a chosen escape corridor while the pursuer shadows it; only redirect at close range.
				retreatHeading = away;
				redirect = true;
			}
		} else retreatHeading = Vec3.ZERO;
		boolean changed = clearanceChanged || next != intent || redirect
				|| !target.getUUID().equals(plannedTarget);
		intent = next;
		if (changed) {
			combatPlanner.reset();
			avoidingTerrain = false;
			avoidance.reset();
			obstaclePlanner.reset();
		}
		// Do not let a previously accepted flat route delay a newly required climb.
		if (clearanceChanged && climbingForClearance) follower = null;
		// Let a committed terrain detour finish; an uncommitted search may still be overtaken
		// by a better combat curve when a door opens or the enemy moves.
		if (avoidingTerrain && avoidance.hasGuidance()) return null;
		int elapsed = youkai.tickCount - lastPlanTick;
		boolean ending = follower == null || follower.completed()
				|| follower.remainingDistance() <= FlightAvoidance.validationHorizon(settings, youkai.getDeltaMovement()) * .5;
		String obstruction = follower == null ? null : obstructionAhead(follower);
		boolean blocked = obstruction != null;
		if (trace != null && blocked && !avoidingTerrain) trace.rejected(follower, youkai.level().getGameTime());
		int retry = avoidingTerrain ? YHModConfig.COMMON.flightCombatObstacleRetryTicks.get() : 5;
		if (!combatPlanner.pending() && (changed || targetMoved(target) || elapsed >= replanTicks
				|| ending && elapsed >= retry || blocked && !avoidingTerrain)) {
			rememberPlan(target);
			beginCombatPlan(combatPlanner, target, intent);
		}
		if (!combatPlanner.pending()) return obstruction;
		FlightPath path = advanceCombatPlan(combatPlanner, target);
		if (path != null) {
			follower = new FlightFollower(path, youkai.position(), FlightFollower.Pacing.ROUTE, false);
			if (avoidingTerrain) { avoidance.reset(); obstaclePlanner.reset(); }
			avoidingTerrain = false;
			return null;
		} else if (!combatPlanner.pending() && (changed || blocked || follower == null || follower.completed())) {
			// A blocked intent may need a route that briefly breaks line of sight around a building.
			follower = null;
		}
		return obstruction;
	}

	@Nullable
	protected FlightPath planCombat(LivingEntity target) {
		var planner = avoidance.combatPlanner();
		beginCombatPlan(planner, target, combatIntent(target));
		return advanceCombatPlan(planner, target);
	}

	private void beginCombatPlan(FlightCombatPlanner planner, LivingEntity target, CombatIntent mode) {
		Vec3 start = youkai.position(), velocity = youkai.getDeltaMovement();
		double horizon = YHModConfig.COMMON.flightCombatPathHorizon.get();
		List<Vec3> primary, opposite = List.of();
		boolean firingPosition = mode != CombatIntent.RETREAT;
		if (mode == CombatIntent.ORBIT) {
			Vec3 radial = start.subtract(target.position()).multiply(1, 0, 1).normalize();
			if (radial.lengthSqr() < 1.0e-8) radial = new Vec3(1, 0, 0);
			double height = combatHeight(target);
			double radius = Math.sqrt(Math.max(0, settings.targetDistance() * settings.targetDistance() - height * height));
			if (climbingForClearance) height = Math.max(height, combatClearanceAltitude - target.getY());
			double angle = Math.min(Math.toRadians(YHModConfig.COMMON.flightCombatTurnAngle.get())
					* (.5 + youkai.getRandom().nextDouble() * .5), horizon / Math.max(1, radius));
			int preferred = youkai.getRandom().nextBoolean() ? 1 : -1;
			double sideSpeed = velocity.dot(new Vec3(-radial.z, 0, radial.x));
			angle = Math.copySign(angle, sideSpeed == 0 ? preferred : sideSpeed);
			primary = orbitAnchors(start, target.position(), radial, radius, height, angle, horizon);
			opposite = orbitAnchors(start, target.position(), radial, radius, height, -angle, horizon);
		} else {
			Vec3 delta = combatDestination(target, mode).subtract(start);
			if (delta.length() > horizon) { delta = delta.normalize().scale(horizon); firingPosition = false; }
			primary = List.of(start.add(delta.scale(1.0 / 3)), start.add(delta.scale(2.0 / 3)), start.add(delta));
		}
		planner.begin(start, velocity, youkai.getBoundingBox(), primary, opposite, firingPosition,
				mode == CombatIntent.RETREAT ? retreatHeading : Vec3.ZERO, settings, youkai.level().getGameTime());
	}

	private List<Vec3> orbitAnchors(Vec3 start, Vec3 center, Vec3 radial, double radius, double height, double angle, double horizon) {
		var points = new ArrayList<Vec3>();
		for (int i = 1; i <= 3; i++) {
			double t = angle * i / 3;
			Vec3 offset = new Vec3(radial.x * Math.cos(t) - radial.z * Math.sin(t), 0,
					radial.x * Math.sin(t) + radial.z * Math.cos(t)).scale(radius);
			Vec3 point = center.add(offset).add(0, height, 0);
			if (climbingForClearance) {
				double fraction = i / 3.0;
				point = new Vec3(point.x, Mth.lerp(fraction, start.y, point.y), point.z);
				Vec3 step = point.subtract(start);
				if (step.length() > horizon * fraction) point = start.add(step.normalize().scale(horizon * fraction));
			}
			points.add(point);
		}
		return points;
	}

	private FlightPath advanceCombatPlan(FlightCombatPlanner planner, LivingEntity target) {
		return planner.advance(youkai.position(), youkai.getDeltaMovement(), youkai.getBoundingBox(), combatPace(target),
				this::blockedCombatRoute, intent == CombatIntent.RETREAT ? null : point -> {
					Vec3 eye = point.add(0, youkai.getEyeY() - youkai.getY(), 0);
					return (combatSight(eye, youkai.getEyePosition()) ? 1 : 0)
							+ (combatSight(eye, target.getEyePosition()) ? 1 : 0);
				}, youkai.level(), youkai.level().getGameTime());
	}

	private boolean combatSight(Vec3 from, Vec3 to) {
		var level = youkai.level();
		var context = CollisionContext.empty();
		// Block-only visibility; a candidate in an unloaded chunk must never load it as a side effect.
		return BlockGetter.traverseBlocks(from, to, context, (shapeContext, pos) -> {
			if (!level.hasChunkAt(pos)) return false;
			return level.getBlockState(pos).getCollisionShape(level, pos, shapeContext).clip(from, to, pos) == null ? null : false;
		}, ignored -> true);
	}

	@Nullable
	private String obstructionAhead(FlightFollower guide) {
		return avoidance.obstruction(guide, youkai.position(), youkai.getDeltaMovement(), youkai.getBoundingBox(),
				settings, this::blockedReason, youkai.level(), youkai.level().getGameTime(), request != null && !avoidingTerrain);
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
