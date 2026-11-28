package dev.xkmc.youkaishomecoming.events;

import com.mojang.blaze3d.platform.InputConstants;
import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;
import dev.xkmc.fastprojectileapi.render.virtual.ClientDanmakuCache;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatMouseMovementClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightClient;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.YHBaseLaserEntity;
import dev.xkmc.youkaishomecoming.content.spell.pilot.DodgePilot;
import dev.xkmc.youkaishomecoming.content.spell.pilot.PilotFlightState;
import dev.xkmc.youkaishomecoming.content.spell.pilot.PilotMotion;
import dev.xkmc.youkaishomecoming.content.spell.pilot.PilotProfile;
import dev.xkmc.youkaishomecoming.content.spell.pilot.PilotState;
import dev.xkmc.youkaishomecoming.content.spell.pilot.predict.BallisticProvider;
import dev.xkmc.youkaishomecoming.content.spell.pilot.predict.MoverExactProvider;
import dev.xkmc.youkaishomecoming.content.spell.pilot.predict.ObservedMotionProvider;
import dev.xkmc.youkaishomecoming.content.spell.pilot.predict.ThreatProviderRegistry;
import dev.xkmc.youkaishomecoming.content.spell.pilot.search.CorridorEvaluator;
import dev.xkmc.youkaishomecoming.content.spell.pilot.search.GroundedModel;
import dev.xkmc.youkaishomecoming.content.spell.pilot.threat.LevelCollisionOracle;
import dev.xkmc.youkaishomecoming.content.spell.pilot.threat.SelfBoxModel;
import dev.xkmc.youkaishomecoming.content.spell.pilot.threat.ThreatFilters;
import dev.xkmc.youkaishomecoming.content.spell.pilot.threat.ThreatSnapshot;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** Client-authoritative player auto-dodge. All three levels share one controller. */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = YoukaisHomecoming.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class AutoDodgeClientHandlers {

	private static final double DEFAULT_ANCHOR_RADIUS = 10.0;
	private static final double INPUT_EPSILON = 1e-8;

	public enum HudMode {
		HIDDEN, IDLE, AUTO, MANUAL, GUIDED
	}

	public enum GuidanceDirection {
		UP, DOWN, LEFT, RIGHT, FORWARD, BACKWARD
	}

	public record HudState(HudMode mode, List<GuidanceDirection> directions) {
		private static final HudState HIDDEN = new HudState(HudMode.HIDDEN, List.of());
		private static final HudState IDLE = new HudState(HudMode.IDLE, List.of());
		private static final HudState AUTO = new HudState(HudMode.AUTO, List.of());
		private static final HudState MANUAL = new HudState(HudMode.MANUAL, List.of());

		public HudState {
			directions = List.copyOf(directions);
		}

		private static HudState guided(List<GuidanceDirection> directions) {
			return new HudState(HudMode.GUIDED, directions);
		}
	}

	private static final ThreatProviderRegistry REGISTRY = new ThreatProviderRegistry();
	private static final ObservedMotionProvider OBSERVED = new ObservedMotionProvider();
	private static final PilotFlightState FLIGHT = new PilotFlightState();
	private static DodgePilot[] flightPilots = createPilots(false,
			PilotProfile.DEFAULT_PLAYER_BASE_SPEED, PilotProfile.DEFAULT_PLAYER_SPEED_STEP);
	private static DodgePilot[] groundPilots = createPilots(true,
			PilotProfile.DEFAULT_PLAYER_BASE_SPEED, PilotProfile.DEFAULT_PLAYER_SPEED_STEP);

	private static boolean providersReady;
	private static int joinScanTicks;
	private static Entity joinedEntity;
	private static int lastAmp = -1;
	private static long profileFingerprint = Long.MIN_VALUE;
	private static Vec3 playerAnchor;
	private static boolean manualOverride;
	private static LocalPlayer trackedPlayer;
	private static boolean pilotAppliedVelocity;
	private static boolean lastFreeFlight;
	private static HudState hudState = HudState.HIDDEN;

	public static boolean isControllingVelocity() {
		return pilotAppliedVelocity && trackedPlayer == Minecraft.getInstance().player;
	}

	public enum RouteAssessment { NOT_EVALUATED, CLEAR, PREDICTED_HIT }

	private static RouteAssessment assessment = RouteAssessment.NOT_EVALUATED;
	private static int assessedTick = -1;

	/** Forecast for the final, terrain-clipped movement through the next simulation tick. */
	public static RouteAssessment routeAssessment() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && player == trackedPlayer && player.tickCount == assessedTick
				&& isControllingVelocity() ? assessment : RouteAssessment.NOT_EVALUATED;
	}

	public static HudState hudState() {
		return hudState;
	}

	private static DodgePilot[] createPilots(boolean grounded, double baseSpeed, double speedStep) {
		DodgePilot[] result = new DodgePilot[3];
		for (int tier = 0; tier < result.length; tier++) {
			PilotProfile profile = PilotProfile.playerTier(tier, baseSpeed, speedStep);
			result[tier] = grounded
					? new DodgePilot(profile, new GroundedModel())
					: new DodgePilot(profile);
		}
		return result;
	}

	private static void ensureProviders() {
		if (providersReady) return;
		REGISTRY.register(new MoverExactProvider());
		REGISTRY.register(new BallisticProvider());
		REGISTRY.register(OBSERVED);
		providersReady = true;
	}

	private static void refreshProfilesIfNeeded() {
		var config = YHModConfig.COMMON;
		double baseSpeed = config.autoDodgeBaseSpeed.get();
		double speedStep = config.autoDodgeSpeedPerTier.get();
		long fingerprint = Double.doubleToLongBits(baseSpeed)
				^ Double.doubleToLongBits(speedStep) * 31;
		if (fingerprint == profileFingerprint) return;
		profileFingerprint = fingerprint;
		flightPilots = createPilots(false, baseSpeed, speedStep);
		groundPilots = createPilots(true, baseSpeed, speedStep);
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		assessedTick = -1;
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.isPaused() || minecraft.player == null || minecraft.level == null) return;
		LocalPlayer player = minecraft.player;
		if (!player.isLocalPlayer()) return;
		trackPlayer(player);
		if (!canControl(player)) {
			deactivate(player);
			return;
		}

		if (!YHModConfig.COMMON.autoDodgeEnabled.get()) {
			deactivate(player);
			return;
		}
		MobEffectInstance effect = player.getEffect(YHEffects.AUTO_DODGE.get());
		if (effect == null) {
			deactivate(player);
			return;
		}

		ensureProviders();
		refreshProfilesIfNeeded();
		int amplifier = Math.min(2, effect.getAmplifier());
		if (amplifier != lastAmp) {
			resetControllers();
			playerAnchor = player.position();
			lastAmp = amplifier;
		}

		Vec3 input = readInputWish(player);
		List<GuidanceDirection> directions = readInputDirections(player);
		boolean controlBias = isPilotControlDown(minecraft);
		if (!controlBias && (input.lengthSqr() > INPUT_EPSILON || CombatMouseMovementClient.isActivelyMoving())) {
			if (!manualOverride) resetControllers();
			manualOverride = true;
			pilotAppliedVelocity = false;
			FLIGHT.reset();
			playerAnchor = player.position();
			hudState = HudState.MANUAL;
			return;
		}
		if (manualOverride) {
			manualOverride = false;
			playerAnchor = player.position();
			resetControllers();
		}
		if (controlBias) player.setSprinting(false);

		Entity extra = joinScanTicks > 0 && joinedEntity != null && joinedEntity.isAlive()
				? joinedEntity : null;
		boolean active = tryDodge(player, amplifier, extra, controlBias ? input : Vec3.ZERO);
		hudState = controlBias && !directions.isEmpty()
				? HudState.guided(directions)
				: active ? HudState.AUTO : HudState.IDLE;
		if (joinScanTicks > 0) joinScanTicks--;
	}

	@SubscribeEvent
	public static void onEntityJoin(EntityJoinLevelEvent event) {
		if (!YHModConfig.COMMON.autoDodgeEnabled.get()) return;
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || player.level() != event.getLevel()
				|| !player.hasEffect(YHEffects.AUTO_DODGE.get())) return;
		trackPlayer(player);
		if (!canControl(player)) return;
		Entity entity = event.getEntity();
		if (!isThreatCandidate(entity) || !ThreatFilters.isHostileTo(player, entity)) return;

		joinedEntity = entity;
		joinScanTicks = 3;
		Vec3 input = readInputWish(player);
		List<GuidanceDirection> directions = readInputDirections(player);
		boolean controlBias = isPilotControlDown(minecraft);
		if (!controlBias && (input.lengthSqr() > INPUT_EPSILON || CombatMouseMovementClient.isActivelyMoving())) return;
		ensureProviders();
		refreshProfilesIfNeeded();
		MobEffectInstance effect = player.getEffect(YHEffects.AUTO_DODGE.get());
		if (effect != null) {
			boolean active = tryDodge(player, Math.min(2, effect.getAmplifier()), entity,
					controlBias ? input : Vec3.ZERO);
			hudState = controlBias && !directions.isEmpty()
					? HudState.guided(directions)
					: active ? HudState.AUTO : HudState.IDLE;
		}
	}

	private static boolean tryDodge(LocalPlayer player, int amplifier, Entity extra, Vec3 inputPreference) {
		assessedTick = -1;
		var config = YHModConfig.COMMON;
		double scanRadius = config.autoDodgeBaseScanRadius.get()
				+ amplifier * config.autoDodgeScanRadiusPerTier.get();
		List<Entity> threats = collectThreats(player, extra, scanRadius);
		if (threats.isEmpty()) {
			releasePilotMotion(player);
			resetControllers();
			return false;
		}

		var oracle = new LevelCollisionOracle(player.level(), player);
		boolean supported = oracle.isSupported(player.getBoundingBox());
		boolean flightAvailable = canUseFlight(player);
		boolean freeFlight = FLIGHT.update(player.tickCount, flightAvailable,
				canVerticalFlight(player), supported);
		DodgePilot pilot = pilotFor(amplifier, freeFlight);
		Vec3 feet = player.position();
		float hitScale = GrazeHelper.getHitBoxScale(player);
		Vec3 eye = new Vec3(player.getX(), player.getEyeY(), player.getZ());
		SelfBoxModel box = SelfBoxModel.playerDanmaku(player.getBoundingBox(), feet, eye, hitScale);
		ThreatSnapshot snapshot = ThreatSnapshot.capture(threats, REGISTRY,
				pilot.profile().predictHorizon(), pilot.profile().threatTopK(), feet);
		if (snapshot.size() == 0) {
			releasePilotMotion(player);
			resetControllers();
			return false;
		}

		if (playerAnchor == null || !pilotAppliedVelocity || lastFreeFlight != freeFlight) {
			// Resume where the player actually is after idle travel, a fall or landing.
			playerAnchor = feet;
			resetControllers();
		}
		lastFreeFlight = freeFlight;
		PilotState state = new PilotState(feet, player.getDeltaMovement(), box);
		state.oracle = oracle;
		state.anchor = playerAnchor;
		state.inputPreference = inputPreference;
		state.inputPreferenceWeight = config.autoDodgeControlWeight.get();
		state.grounded = !freeFlight;
		state.hitBoxScale = hitScale;
		state.tick = player.tickCount;
		state.deadlineNanos = System.nanoTime() + pilot.profile().timeBudgetNanos();
		applyNavigationDefaults(state, pilot.profile());
		state.arena = new AABB(
				playerAnchor.x - DEFAULT_ANCHOR_RADIUS, playerAnchor.y - 4,
				playerAnchor.z - DEFAULT_ANCHOR_RADIUS,
				playerAnchor.x + DEFAULT_ANCHOR_RADIUS, playerAnchor.y + 6,
				playerAnchor.z + DEFAULT_ANCHOR_RADIUS);

		Vec3 desired = pilot.tick(snapshot, state);
		if (!freeFlight && flightAvailable) {
			if (desired.y > INPUT_EPSILON) {
				// A normal ground jump may become a takeoff; it is never injected in midair.
				FLIGHT.takeOff();
				freeFlight = true;
			} else {
				var groundScore = pilot.scorer().score(snapshot, box, feet, desired, 0, state);
				boolean guidedUp = inputPreference.y > INPUT_EPSILON;
				boolean blocked = desired.lengthSqr() < INPUT_EPSILON
						&& groundScore.minClearance() < pilot.profile().searchEnterClearance();
				if (guidedUp || blocked || !groundScore.isAlive()) {
					// Reuse this tick's deadline; a second route search gets no extra budget.
					state.grounded = false;
					state.velocity = player.getDeltaMovement();
					DodgePilot flightPilot = pilotFor(amplifier, true);
					Vec3 candidate = flightPilot.tick(snapshot, state);
					var flightScore = flightPilot.scorer().score(snapshot, box, feet, candidate, 0, state);
					boolean canLaunch = player.getAbilities().mayfly || !player.onGround()
							|| candidate.y > INPUT_EPSILON && oracle.isSupportedPath(player.getBoundingBox(), candidate);
					if (canLaunch && candidate.lengthSqr() > INPUT_EPSILON && flightScore.isAlive()
							&& (guidedUp && candidate.y > INPUT_EPSILON || !groundScore.isAlive()
							|| flightScore.minClearance() > groundScore.minClearance())) {
						desired = candidate;
						pilot = flightPilot;
						FLIGHT.takeOff();
						freeFlight = true;
					}
				}
			}
		}

		if (freeFlight) {
			Vec3 walking = new Vec3(desired.x, 0, desired.z);
			boolean wantsLift = desired.y > INPUT_EPSILON;
			state.grounded = true;
			boolean safeGroundCourse = supported && !wantsLift
					&& CorridorEvaluator.evaluate(snapshot, state, pilot.scorer(), walking,
					Math.min(pilot.profile().searchDepth(), snapshot.horizon())).collisionFree();
			if (FLIGHT.landIfReady(player.tickCount, pilot.profile().planCommitTicks(), wantsLift, safeGroundCourse)) {
				desired = walking;
				if (player.getAbilities().flying) {
					player.getAbilities().flying = false;
					player.onUpdateAbilities();
				}
				if (player.onGround() && player.isFallFlying()) player.stopFallFlying();
			} else if (!supported || wantsLift || !oracle.isSupportedPath(player.getBoundingBox(), desired)) {
				startFlight(player);
			}
		}

		boolean activeFlight = canVerticalFlight(player);
		if (activeFlight) desired = PilotMotion.limitSpeed(desired, pilot.profile().highSpeed());
		else if (desired.y < 0) desired = new Vec3(desired.x, 0, desired.z);
		Vec3 movement = applyVelocity(player, desired, activeFlight);
		var selected = pilot.scorer().score(snapshot, box, feet, movement, 0);
		assessment = selected.hardHit() ? RouteAssessment.PREDICTED_HIT : RouteAssessment.CLEAR;
		assessedTick = player.tickCount;
		return true;
	}

	private static void applyNavigationDefaults(PilotState state, PilotProfile profile) {
		state.wallClearanceRadius = profile.wallClearanceRadius();
		state.wallClearanceGain = profile.wallClearanceGain();
		state.wallClearanceDangerDist = profile.wallClearanceDangerDist();
		state.wallClearanceSafeDist = profile.wallClearanceSafeDist();
	}

	private static Vec3 applyVelocity(LocalPlayer player, Vec3 desired, boolean freeFlight) {
		Vec3 requested = PilotMotion.playerVelocity(desired, player.getDeltaMovement(), freeFlight, player.onGround());
		var oracle = new LevelCollisionOracle(player.level(), player);
		AABB body = player.getBoundingBox();
		Vec3 resolved = oracle.resolveMovement(body, requested);
		if (!freeFlight && oracle.isSupported(body) && !oracle.isSupportedPath(body, resolved)) {
			// Collision clipping can change a planned diagonal; check its footing too.
			resolved = oracle.resolveMovement(body, new Vec3(0, resolved.y, 0));
		}
		player.setDeltaMovement(PilotMotion.afterCollision(requested, resolved, freeFlight));
		player.hurtMarked = true;
		player.hasImpulse = true;
		pilotAppliedVelocity = true;
		return player.getDeltaMovement();
	}

	private static boolean canVerticalFlight(LocalPlayer player) {
		return player.getAbilities().flying || player.isFallFlying();
	}

	private static boolean canControl(LocalPlayer player) {
		return !dev.xkmc.youkaishomecoming.content.entity.flight.PlayerRouteMotion.controls(player)
				&& player.isAlive() && !player.isSpectator() && !player.isPassenger()
				&& !player.isSleeping() && !player.hasEffect(YHEffects.BEATEN.get());
	}

	private static boolean canUseFlight(LocalPlayer player) {
		return player.getAbilities().mayfly || player.isFallFlying()
				|| !player.isInWater() && !player.onClimbable() && !player.hasEffect(MobEffects.LEVITATION)
				&& player.getItemBySlot(EquipmentSlot.CHEST).canElytraFly(player);
	}

	private static void startFlight(LocalPlayer player) {
		if (canVerticalFlight(player)) return;
		if (player.getAbilities().mayfly) {
			player.getAbilities().flying = true;
			player.onUpdateAbilities();
		} else if (!player.onClimbable() && player.tryToStartFallFlying()) {
			// Keep Forge/item flight checks and the ordinary server request in the loop.
			player.connection.send(new ServerboundPlayerCommandPacket(player,
					ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
		}
	}

	private static Vec3 readInputWish(LocalPlayer player) {
		float forward = player.input.forwardImpulse;
		float strafe = player.input.leftImpulse;
		double vertical = player.input.jumping ? 1 : player.input.shiftKeyDown ? -1 : 0;
		Vec3 look = player.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0, look.z);
		if (flat.lengthSqr() < 1e-8) flat = new Vec3(0, 0, 1);
		flat = flat.normalize();
		Vec3 left = new Vec3(flat.z, 0, -flat.x);
		return flat.scale(forward).add(left.scale(strafe)).add(0, vertical, 0);
	}

	private static boolean isPilotControlDown(Minecraft minecraft) {
		InputConstants.Key key;
		try {
			key = InputConstants.getKey(YHModConfig.CLIENT.autoDodgePilotControlKey.get());
			if (key.getType() != InputConstants.Type.KEYSYM || key.getValue() == GLFW.GLFW_KEY_UNKNOWN) {
				key = InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_LEFT_CONTROL);
			}
		} catch (IllegalArgumentException ignored) {
			key = InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_LEFT_CONTROL);
		}
		if (CombatFlightClient.usesManualFlight(minecraft.player) && !CombatFlightClient.isClassicLayout()
				&& minecraft.options.keySprint.getKey().equals(key)) return false;
		return InputConstants.isKeyDown(minecraft.getWindow().getWindow(), key.getValue());
	}

	private static List<GuidanceDirection> readInputDirections(LocalPlayer player) {
		List<GuidanceDirection> result = new ArrayList<>(3);
		if (player.input.jumping) result.add(GuidanceDirection.UP);
		if (player.input.shiftKeyDown) result.add(GuidanceDirection.DOWN);
		if (player.input.leftImpulse > 0) result.add(GuidanceDirection.LEFT);
		if (player.input.leftImpulse < 0) result.add(GuidanceDirection.RIGHT);
		if (player.input.forwardImpulse > 0) result.add(GuidanceDirection.FORWARD);
		if (player.input.forwardImpulse < 0) result.add(GuidanceDirection.BACKWARD);
		return result;
	}

	private static List<Entity> collectThreats(LocalPlayer player, Entity extra, double scanRadius) {
		AABB area = player.getBoundingBox().inflate(scanRadius);
		List<Entity> result = new ArrayList<>();
		Vec3 self = player.getBoundingBox().getCenter();
		double radiusSqr = scanRadius * scanRadius;
		for (Entity entity : player.level().getEntities(player, area,
				AutoDodgeClientHandlers::isThreatCandidate)) {
			if (ThreatFilters.isHostileTo(player, entity)) result.add(entity);
		}
		try {
			for (SimplifiedProjectile projectile : ClientDanmakuCache.get(player.level()).snapshot()) {
				if (!projectile.isValid() || threatScanDistSqr(projectile, self) > radiusSqr) continue;
				if (ThreatFilters.isHostileTo(player, projectile)) result.add(projectile);
			}
		} catch (Throwable ignored) {
		}
		if (extra != null && isThreatCandidate(extra) && ThreatFilters.isHostileTo(player, extra)
				&& !result.contains(extra)) result.add(extra);
		return result;
	}

	private static double threatScanDistSqr(Entity entity, Vec3 self) {
		if (entity instanceof YHBaseLaserEntity laser) {
			Vec3 start = laser.beamStart();
			Vec3 direction = laser.getLookAngle();
			if (direction.lengthSqr() < 1e-12) direction = new Vec3(0, 0, 1);
			float length = (float) Math.max(laser.getLength(), laser.effectiveLength(0));
			if (length <= 0.01f) return start.distanceToSqr(self);
			return distPointToSegmentSqr(self, start, start.add(direction.normalize().scale(length)));
		}
		return entity.position().distanceToSqr(self);
	}

	private static double distPointToSegmentSqr(Vec3 point, Vec3 start, Vec3 end) {
		Vec3 segment = end.subtract(start);
		double lengthSqr = segment.lengthSqr();
		if (lengthSqr < 1e-12) return point.distanceToSqr(start);
		double t = Math.max(0, Math.min(1, point.subtract(start).dot(segment) / lengthSqr));
		return point.distanceToSqr(start.add(segment.scale(t)));
	}

	private static boolean isThreatCandidate(Entity entity) {
		return entity instanceof Projectile || entity instanceof SimplifiedProjectile;
	}

	private static DodgePilot pilotFor(int amplifier, boolean freeFlight) {
		return (freeFlight ? flightPilots : groundPilots)[Math.max(0, Math.min(2, amplifier))];
	}

	private static void resetControllers() {
		for (DodgePilot pilot : flightPilots) pilot.reset();
		for (DodgePilot pilot : groundPilots) pilot.reset();
	}

	private static void trackPlayer(LocalPlayer player) {
		if (trackedPlayer == player) return;
		if (trackedPlayer != null) releasePilotMotion(trackedPlayer);
		resetControllers();
		OBSERVED.clear();
		lastAmp = -1;
		playerAnchor = null;
		manualOverride = false;
		FLIGHT.reset();
		joinScanTicks = 0;
		joinedEntity = null;
		trackedPlayer = player;
		hudState = HudState.HIDDEN;
	}

	private static void releasePilotMotion(LocalPlayer player) {
		FLIGHT.reset();
		if (!pilotAppliedVelocity) return;
		Vec3 current = player.getDeltaMovement();
		double y = canVerticalFlight(player) ? 0 : current.y;
		player.setDeltaMovement(0, y, 0);
		player.hurtMarked = true;
		player.hasImpulse = true;
		pilotAppliedVelocity = false;
	}

	private static void deactivate(LocalPlayer player) {
		releasePilotMotion(player);
		hudState = HudState.HIDDEN;
		if (lastAmp < 0) return;
		resetControllers();
		OBSERVED.clear();
		lastAmp = -1;
		playerAnchor = null;
		manualOverride = false;
		joinScanTicks = 0;
		joinedEntity = null;
	}
}
