package dev.xkmc.youkaishomecoming.content.spell.pilot;

import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.IYHDanmaku;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuHitBox;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.spell.pilot.predict.BallisticProvider;
import dev.xkmc.youkaishomecoming.content.spell.pilot.predict.MoverExactProvider;
import dev.xkmc.youkaishomecoming.content.spell.pilot.predict.ObservedMotionProvider;
import dev.xkmc.youkaishomecoming.content.spell.pilot.predict.ThreatProviderRegistry;
import dev.xkmc.youkaishomecoming.content.spell.pilot.threat.LevelCollisionOracle;
import dev.xkmc.youkaishomecoming.content.spell.pilot.threat.SelfBoxModel;
import dev.xkmc.youkaishomecoming.content.spell.pilot.threat.ThreatFilters;
import dev.xkmc.youkaishomecoming.content.spell.pilot.threat.ThreatSnapshot;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Server-side pilot used by live {@link YoukaiEntity} instances. */
public final class YoukaiDodgePilot {

	private final ThreatProviderRegistry registry = new ThreatProviderRegistry();
	private final ObservedMotionProvider observed = new ObservedMotionProvider();
	private DodgePilot pilot = new DodgePilot(PilotProfile.SERVER_BUDGET);
	private long profileFingerprint = Long.MIN_VALUE;
	private Vec3 heldVelocity = Vec3.ZERO;
	private Vec3 anchor;
	private int holdTicks;
	private boolean advisingFlight;
	private Vec3 heldOffset = Vec3.ZERO;

	public YoukaiDodgePilot() {
		pilot.debugView().enabled = false;
		registry.register(new MoverExactProvider());
		registry.register(new BallisticProvider());
		registry.register(observed);
	}

	public void tick(YoukaiEntity entity) {
		if (advisingFlight) reset();
		var config = YHModConfig.COMMON;
		if (!config.youkaiAutoDodgeEnabled.get() || !entity.hasEffect(YHEffects.AUTO_DODGE.get()) ||
				entity.getTarget() == null || !entity.isAlive()) {
			reset();
			return;
		}

		if (holdTicks > 0) {
			holdTicks--;
			apply(entity, heldVelocity, config.youkaiAutoDodgeMaxSpeed.get());
			return;
		}

		refreshProfile();
		double radius = config.youkaiAutoDodgeScanRadius.get();
		List<Entity> threats = entity.level().getEntities(entity, entity.getBoundingBox().inflate(radius),
				candidate -> isProjectile(candidate) && ThreatFilters.isHostileTo(entity, candidate));
		if (threats.isEmpty()) {
			reset();
			return;
		}

		Vec3 feet = entity.position();
		if (anchor == null) anchor = feet;
		ThreatSnapshot snapshot = ThreatSnapshot.capture(threats, registry,
				pilot.profile().predictHorizon(), pilot.profile().threatTopK(), feet);
		if (snapshot.size() == 0) {
			reset();
			return;
		}

		PilotState state = new PilotState(feet, entity.getDeltaMovement(),
				SelfBoxModel.youkaiDanmaku(entity.getBbWidth(), entity.getBbHeight(),
						entity.getEyeY() - entity.getY(), DanmakuHitBox.scale(entity)));
		state.oracle = new LevelCollisionOracle(entity.level(), entity);
		state.anchor = anchor;
		state.arena = new AABB(anchor.x - 10, anchor.y - 5, anchor.z - 10,
				anchor.x + 10, anchor.y + 7, anchor.z + 10);
		state.tick = entity.tickCount;
		state.wallClearanceRadius = config.youkaiAutoDodgeWallClearanceRadius.get();
		state.wallClearanceGain = config.youkaiAutoDodgeWallClearanceGain.get();
		state.wallClearanceDangerDist = config.youkaiAutoDodgeWallClearanceDangerDist.get();
		state.wallClearanceSafeDist = config.youkaiAutoDodgeWallClearanceSafeDist.get();

		Vec3 desired = pilot.tick(snapshot, state);
		if (!entity.isFlying()) {
			desired = new Vec3(desired.x, entity.getDeltaMovement().y, desired.z);
		}
		heldVelocity = desired;
		holdTicks = Math.max(0, config.youkaiAutoDodgeTickInterval.get() - 1);
		apply(entity, desired, config.youkaiAutoDodgeMaxSpeed.get());
	}

	/** Navigation-biased advice. The caller, not this pilot, owns smoothing and the final velocity. */
	public Vec3 suggest(YoukaiEntity entity, Vec3 preferred) {
		if (!advisingFlight) reset();
		advisingFlight = true;
		var config = YHModConfig.COMMON;
		if (!config.youkaiAutoDodgeEnabled.get() || entity.getTarget() == null || !entity.isAlive()) {
			reset();
			return preferred;
		}
		if (holdTicks > 0) {
			holdTicks--;
			// Cache only the correction: a changed route must not be replaced with an old absolute velocity.
			return preferred.add(heldOffset);
		}
		refreshProfile();
		List<Entity> threats = entity.level().getEntities(entity,
				entity.getBoundingBox().inflate(config.youkaiAutoDodgeScanRadius.get()),
				candidate -> isProjectile(candidate) && ThreatFilters.isHostileTo(entity, candidate));
		if (threats.isEmpty()) { reset(); return preferred; }
		Vec3 feet = entity.position();
		ThreatSnapshot snapshot = ThreatSnapshot.capture(threats, registry,
				pilot.profile().predictHorizon(), pilot.profile().threatTopK(), feet);
		if (snapshot.size() == 0) { reset(); return preferred; }
		PilotState state = new PilotState(feet, entity.getDeltaMovement(),
				SelfBoxModel.youkaiDanmaku(entity.getBbWidth(), entity.getBbHeight(),
						entity.getEyeY() - entity.getY(), DanmakuHitBox.scale(entity)));
		state.oracle = new LevelCollisionOracle(entity.level(), entity);
		state.anchor = feet;
		state.inputPreference = preferred;
		state.tick = entity.tickCount;
		state.wallClearanceRadius = config.youkaiAutoDodgeWallClearanceRadius.get();
		state.wallClearanceGain = config.youkaiAutoDodgeWallClearanceGain.get();
		state.wallClearanceDangerDist = config.youkaiAutoDodgeWallClearanceDangerDist.get();
		state.wallClearanceSafeDist = config.youkaiAutoDodgeWallClearanceSafeDist.get();
		Vec3 desired = pilot.tick(snapshot, state);
		heldOffset = desired.subtract(preferred);
		holdTicks = Math.max(0, config.youkaiAutoDodgeTickInterval.get() - 1);
		return desired;
	}

	private void refreshProfile() {
		var config = YHModConfig.COMMON;
		long fingerprint = Double.doubleToLongBits(config.youkaiAutoDodgeHighSpeed.get())
				^ Double.doubleToLongBits(config.youkaiAutoDodgeLowSpeed.get()) * 31
				^ ((long) config.youkaiAutoDodgeThreatTopK.get() << 16)
				^ config.youkaiAutoDodgePredictHorizon.get();
		if (fingerprint == profileFingerprint) return;
		profileFingerprint = fingerprint;
		boolean debug = pilot.debugView().enabled;
		pilot = new DodgePilot(PilotProfile.SERVER_BUDGET.withMotion(
				config.youkaiAutoDodgeHighSpeed.get(),
				config.youkaiAutoDodgeLowSpeed.get(),
				config.youkaiAutoDodgeThreatTopK.get(),
				config.youkaiAutoDodgePredictHorizon.get()));
		pilot.debugView().enabled = debug;
	}

	public dev.xkmc.youkaishomecoming.content.spell.pilot.debug.PilotDebugView debug(boolean enabled) {
		var view = pilot.debugView();
		if (view.enabled && !enabled) view.clear();
		view.enabled = enabled;
		return view;
	}

	private static boolean isProjectile(Entity entity) {
		return entity instanceof Projectile || entity instanceof SimplifiedProjectile || entity instanceof IYHDanmaku;
	}

	private static void apply(YoukaiEntity entity, Vec3 desired, double maxSpeed) {
		if (desired.length() > maxSpeed) {
			desired = desired.normalize().scale(maxSpeed);
		}
		var oracle = new LevelCollisionOracle(entity.level(), entity);
		if (desired.lengthSqr() > 1.0e-8 && (!oracle.isPathFree(entity.getBoundingBox(), desired)
				|| !oracle.isFree(entity.getBoundingBox().move(desired)))) return;
		entity.getNavigation().stop();
		entity.setDeltaMovement(desired);
		entity.hasImpulse = true;
	}

	public void reset() {
		pilot.reset();
		observed.clear();
		heldVelocity = Vec3.ZERO;
		anchor = null;
		holdTicks = 0;
		advisingFlight = false;
		heldOffset = Vec3.ZERO;
	}
}
