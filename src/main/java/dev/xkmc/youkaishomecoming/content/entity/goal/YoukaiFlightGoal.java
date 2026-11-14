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
		var next = new FlightFollower(new FlightPath(youkai.position(), youkai.getDeltaMovement(), route.waypoints()), youkai.position());
		request = route;
		owner = requestedOwner;
		routeLevel = youkai.level();
		settings = route.settings();
		follower = next;
		reachedWaypoints = 0;
		waypointCount = route.waypoints().size();
		routeStatus = "PENDING";
		youkai.resetFlightDodge();
		return true;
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
	}

	@Override
	public void tick() {
		movementUpdated = false;
		// Retain the existing cooldowns, melee and shooting. Only movement is overridden.
		super.tick();
		if (!movementUpdated) updateFlight();
		youkai.setAggressive(youkai.getTarget() != null);
		if (settings != null && settings.facing() == FlightSettings.Facing.TRAVEL) {
			Vec3 velocity = youkai.getDeltaMovement();
			if (velocity.lengthSqr() > 1.0e-8) {
				Vec3 look = youkai.getEyePosition().add(velocity.normalize().scale(16));
				youkai.getLookControl().setLookAt(look.x, look.y, look.z, 10, 10);
			}
		}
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
			spellSuspended = false;
		}
		LivingEntity target = combatTarget();
		if (request == null) {
			settings = combatSettings();
			if (target == null) return;
			var c = YHModConfig.COMMON;
			int elapsed = youkai.tickCount - lastPlanTick;
			boolean targetChanged = !target.getUUID().equals(plannedTarget)
					|| target.position().distanceTo(plannedTargetPosition) > c.flightCombatReplanDistance.get();
			if (targetChanged || elapsed >= replanTicks
					|| (follower == null || follower.completed()) && elapsed >= 5) {
				youkai.resetFlightDodge();
				lastPlanTick = youkai.tickCount;
				replanTicks = combatReplanTicks();
				plannedTarget = target.getUUID();
				plannedTargetPosition = target.position();
				FlightPath path = planCombat(target);
				follower = path == null ? null : new FlightFollower(path, youkai.position());
			}
		}
		if (follower == null) { hold("BLOCKED_ROUTE"); return; }
		Vec3 desired = follower.desiredVelocity(youkai.position(), youkai.getDeltaMovement(), settings,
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
		// The pilot supplies advice, never a second entity velocity write or a fixed arena anchor.
		if (request == null && usesDodgeAdvice()) desired = youkai.suggestFlightDodge(desired);
		if (desired.length() > settings.maxSpeed()) desired = desired.normalize().scale(settings.maxSpeed());
		Vec3 velocity = constrainVelocity(FlightFollower.accelerate(youkai.getDeltaMovement(), desired, settings.maxAcceleration()));
		String blocked = blockedReason(youkai.getBoundingBox().expandTowards(velocity));
		if (blocked != null) { hold(blocked); return; }
		youkai.setDeltaMovement(velocity);
		youkai.hasImpulse = true;
		movementStatus = "ACTIVE";
	}

	private void hold(String reason) {
		youkai.setDeltaMovement(Vec3.ZERO);
		youkai.hasImpulse = true;
		movementStatus = reason;
		if (request != null) routeStatus = reason;
	}

	private void finishRoute(String status) {
		request = null;
		routeLevel = null;
		routeStatus = status;
		follower = null;
		plannedTarget = null;
		lastPlanTick = Integer.MIN_VALUE / 2;
	}

	@Nullable
	protected LivingEntity combatTarget() {
		LivingEntity target = youkai.getTarget();
		if (target != null) return target;
		// Temporary target invulnerability must not make a combatant land between attack windows.
		List<LivingEntity> tracked = youkai.targets.getTargets();
		return tracked.isEmpty() ? null : tracked.get(0);
	}

	protected FlightSettings combatSettings() { return FlightSettings.defaults(); }

	protected int combatReplanTicks() { return YHModConfig.COMMON.flightCombatReplanTicks.get(); }

	protected boolean usesDodgeAdvice() { return true; }

	protected boolean checksTerrainCollision() { return true; }

	protected Vec3 constrainVelocity(Vec3 velocity) { return velocity; }

	@Nullable
	protected FlightPath planCombat(LivingEntity target) {
		var c = YHModConfig.COMMON;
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
			boolean safe = true;
			Vec3 previous = youkai.position();
			double horizon = Math.min(path.length(), settings.lookAhead() + settings.maxSpeed() * settings.maxSpeed() / (2 * settings.maxAcceleration()));
			for (double s = 0; s <= horizon; s += Math.max(youkai.getBbWidth(), 0.5)) {
				Vec3 next = path.sample(s).position();
				AABB sweep = youkai.getBoundingBox().move(previous.subtract(youkai.position())).expandTowards(next.subtract(previous));
				if (blockedReason(sweep) != null) { safe = false; break; }
				previous = next;
			}
			if (safe) return path;
		}
		return null;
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
