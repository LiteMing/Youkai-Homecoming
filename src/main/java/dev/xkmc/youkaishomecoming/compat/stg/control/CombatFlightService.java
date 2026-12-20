package dev.xkmc.youkaishomecoming.compat.stg.control;

import dev.xkmc.youkaishomecoming.compat.stg.YHStgApi;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightGlideMath.BoostSettings;
import dev.xkmc.youkaishomecoming.compat.stg.event.CombatFlightBoostEvent;
import dev.xkmc.youkaishomecoming.compat.stg.event.CombatFlightRollEvent;
import dev.xkmc.youkaishomecoming.compat.ysm.YsmPresentationRuntime;
import dev.xkmc.youkaishomecoming.content.capability.DanmakuProtection;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.entity.flight.PlayerRouteMotion;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server-authoritative authorization, hooks, cooldowns, and danmaku protection for combat flight
 * boost and barrel-roll maneuvers.
 * Intentionally keeps Entity#isFallFlying() and abilities.flying untouched so combat flight never
 * conflicts with vanilla elytra physics.
 */
public final class CombatFlightService {

	private static final String ROLL_PROTECTION_SOURCE = "youkaishomecoming:flight_roll";
	private static final Map<UUID, State> STATES = new HashMap<>();

	private static final class State {
		CombatFlightRegime regime = CombatFlightRegime.INACTIVE;
		long rollEndTick;
		long cooldownUntilTick;
		boolean returnToBoost;
		boolean glidePoseRequested;
		BoostSettings boostStart;
		BoostSettings boost;
		Vec3 boostDir = Vec3.ZERO;
	}

	private CombatFlightService() {}

	public static boolean isPoweredGlideActive(LivingEntity entity) {
		if (!(entity instanceof ServerPlayer player)) return false;
		State state = STATES.get(player.getUUID());
		return state != null && state.regime.isPoweredGlide();
	}

	public static CombatFlightRegime getRegime(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		return state == null ? CombatFlightRegime.INACTIVE : state.regime;
	}

	public static boolean eligible(ServerPlayer player) {
		return YHModConfig.COMMON.combatFlightPoweredGlideEnabled.get()
				&& player.isAlive() && !player.isSpectator() && !player.isPassenger()
				&& !player.onGround() && !player.isInWaterOrBubble() && !player.isInLava()
				&& !player.onClimbable() && !player.hasEffect(MobEffects.LEVITATION)
				&& !player.hasEffect(YHEffects.BEATEN.get())
				&& GrazeCapability.HOLDER.get(player).isInDanmakuCombat()
				&& PlayerRouteMotion.eligible(player)
				&& !PlayerRouteMotion.controls(player)
				&& !PlayerRouteMotion.spellOwnsMovement(player)
				&& player.getAbilities().mayfly
				&& player.getAbilities().flying;
	}

	public static void handleAction(ServerPlayer player, CombatFlightActionToServer packet) {
		if (packet == null) return;
		switch (packet.action) {
			case CombatFlightActionToServer.BOOST_START -> startBoost(player, packet);
			case CombatFlightActionToServer.BOOST_STOP -> stopBoost(player);
			case CombatFlightActionToServer.ROLL_REQUEST -> startRoll(player, packet);
			case CombatFlightActionToServer.BOOST_INPUT -> updateBoostInput(player, packet);
			default -> {}
		}
	}

	private static BoostSettings settings(CombatFlightBoostEvent event) {
		return new BoostSettings(event.getConstantVelocity(), event.getTargetSpeed(), event.getFrictionFactor(),
				YHModConfig.COMMON.combatFlightBoostStrafeScale.get());
	}

	public static boolean startBoost(ServerPlayer player, CombatFlightActionToServer packet) {
		return startBoost(player, packet.yaw, packet.pitch, sanitizeDir(packet.dirX, packet.dirY, packet.dirZ));
	}

	public static boolean startBoost(ServerPlayer player, float yaw, float pitch, Vec3 desiredDir) {
		if (!eligible(player)) {
			sync(player, CombatFlightRegime.HOVER, false, Vec3.ZERO, 0, 0, 0, 0, false);
			return false;
		}
		double cVel = YHModConfig.COMMON.combatFlightBoostConstantVelocity.get();
		double target = YHModConfig.COMMON.combatFlightBoostTargetSpeed.get();
		double friction = YHModConfig.COMMON.combatFlightBoostFriction.get();
		CombatFlightBoostEvent.Start event = new CombatFlightBoostEvent.Start(player, cVel, target, friction);
		if (MinecraftForge.EVENT_BUS.post(event)) {
			sync(player, CombatFlightRegime.HOVER, false, Vec3.ZERO, 0, 0, 0, 0, false);
			return false;
		}
		State state = state(player);
		state.regime = CombatFlightRegime.BOOST;
		state.boostStart = state.boost = settings(event);
		state.boostDir = desiredDir.lengthSqr() > 1.0E-6
				? desiredDir.normalize()
				: CombatFlightCameraMath.forward3D(Float.isFinite(yaw) ? yaw : player.getYRot(),
						Float.isFinite(pitch) ? Mth.clamp(pitch, -89.0f, 89.0f) : player.getXRot());
		state.returnToBoost = true;
		setGlidePose(player, state, true);
		sync(player, CombatFlightRegime.BOOST, false, Vec3.ZERO, 0, 0, 0, 0, true);
		return true;
	}

	private static void updateBoostInput(ServerPlayer player, CombatFlightActionToServer packet) {
		State state = STATES.get(player.getUUID());
		if (state == null || !state.regime.isPoweredGlide()) return;
		Vec3 dir = sanitizeDir(packet.dirX, packet.dirY, packet.dirZ);
		if (dir.lengthSqr() > 1.0E-6) {
			state.boostDir = dir.normalize();
		}
	}

	public static void stopBoost(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		if (state == null) return;
		state.returnToBoost = false;
		state.boostStart = state.boost = null;
		if (state.regime == CombatFlightRegime.BOOST) {
			state.regime = CombatFlightRegime.HOVER;
			setGlidePose(player, state, false);
			sync(player, CombatFlightRegime.HOVER, false, Vec3.ZERO, 0, 0, 0, 0, false);
		}
	}

	public static boolean startRoll(ServerPlayer player, CombatFlightActionToServer packet) {
		int strafe = Mth.clamp(packet.strafe, -1, 1);
		int forward = Mth.clamp(packet.forward, -1, 1);
		long now = player.level().getGameTime();
		State state = state(player);
		if (!eligible(player) || now < state.cooldownUntilTick) {
			CombatFlightRegime fallback = state.regime.isPoweredGlide() ? state.regime : CombatFlightRegime.HOVER;
			sync(player, fallback, false, Vec3.ZERO, (int) Math.max(0, state.cooldownUntilTick - now),
					0, 0, 0, state.returnToBoost);
			return false;
		}
		boolean fromBoost = packet.returnToBoost || state.regime == CombatFlightRegime.BOOST;
		double defaultImpulse = YHModConfig.COMMON.combatFlightRollImpulse.get();
		int defaultProtect = YHModConfig.COMMON.combatFlightRollProtectionTicks.get();
		int defaultCooldown = YHModConfig.COMMON.combatFlightRollCooldownTicks.get();
		int defaultDuration = YHModConfig.COMMON.combatFlightRollDurationTicks.get();
		CombatFlightRollEvent event = new CombatFlightRollEvent(player, strafe, forward, fromBoost,
				defaultImpulse, defaultProtect, defaultCooldown, defaultDuration);
		if (MinecraftForge.EVENT_BUS.post(event)) {
			CombatFlightRegime fallback = state.regime.isPoweredGlide() ? state.regime : CombatFlightRegime.HOVER;
			sync(player, fallback, false, Vec3.ZERO, (int) Math.max(0, state.cooldownUntilTick - now),
					0, 0, 0, state.returnToBoost);
			return false;
		}

		float yaw = Float.isFinite(packet.yaw) ? packet.yaw : player.getYRot();
		float pitch = Float.isFinite(packet.pitch) ? Mth.clamp(packet.pitch, -89.0f, 89.0f) : player.getXRot();
		float roll = Float.isFinite(packet.roll) ? packet.roll : 0.0f;
		Vec3 axis = CombatFlightGlideMath.rollAxisForRequest(yaw, pitch, roll, strafe, forward);

		if (event.getProtectionTicks() > 0) {
			DanmakuProtection.grant(player, ROLL_PROTECTION_SOURCE, event.getProtectionTicks());
		}
		if (event.getEraseRadius() > 0.0) {
			YHStgApi.eraseActiveDanmaku(player, event.getEraseRadius(), false);
		}
		if (event.getBlinkDistance() > 0.0 && axis.lengthSqr() > 1.0E-8) {
			double dist = sweepSafeDistance(player, axis, event.getBlinkDistance());
			if (dist > 0.0) {
				player.teleportTo(player.getX() + axis.x * dist, player.getY() + axis.y * dist, player.getZ() + axis.z * dist);
			}
		}

		state.regime = CombatFlightRegime.ROLL;
		state.returnToBoost = fromBoost;
		state.cooldownUntilTick = now + event.getCooldownTicks();
		state.rollEndTick = now + event.getDurationTicks();
		setGlidePose(player, state, true);

		Vec3 impulse = axis.scale(event.getImpulse());
		sync(player, CombatFlightRegime.ROLL, true, impulse, event.getCooldownTicks(),
				event.getDurationTicks(), strafe, forward, fromBoost);
		return true;
	}

	public static void tick(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		if (state == null || !state.regime.isPoweredGlide()) return;

		if (!eligible(player)) {
			clear(player, false);
			return;
		}

		long now = player.level().getGameTime();
		if (state.regime == CombatFlightRegime.ROLL) {
			if (now >= state.rollEndTick) {
				if (state.returnToBoost) {
					if (state.boostStart == null) {
						// A roll request alone cannot authorize boost.
						if (!startBoost(player, player.getYRot(), player.getXRot(), state.boostDir)) {
							state.regime = CombatFlightRegime.HOVER;
							state.returnToBoost = false;
							setGlidePose(player, state, false);
						}
					} else {
						state.regime = CombatFlightRegime.BOOST;
						sync(player, CombatFlightRegime.BOOST, false, Vec3.ZERO, 0, 0, 0, 0, true);
					}
				} else {
					state.regime = CombatFlightRegime.HOVER;
					setGlidePose(player, state, false);
					sync(player, CombatFlightRegime.HOVER, false, Vec3.ZERO, 0, 0, 0, 0, false);
				}
			}
			return;
		}

		if (state.regime == CombatFlightRegime.BOOST) {
			// Each tick starts from the accepted Start values, never from last tick's modifier.
			BoostSettings base = state.boostStart;
			CombatFlightBoostEvent.Tick event = new CombatFlightBoostEvent.Tick(player,
					base.thrust(), base.speed(), base.response());
			if (MinecraftForge.EVENT_BUS.post(event)) {
				stopBoost(player);
				return;
			}
			BoostSettings updated = settings(event);
			if (!updated.equals(state.boost)) {
				state.boost = updated;
				sync(player, CombatFlightRegime.BOOST, false, Vec3.ZERO, 0, 0, 0, 0, true);
			}
		}
	}

	public static void clear(ServerPlayer player, boolean restoreHover) {
		State state = STATES.remove(player.getUUID());
		if (state == null) return;
		if (state.glidePoseRequested) {
			setGlidePose(player, state, false);
		}
		if (state.regime.isPoweredGlide()) {
			sync(player, restoreHover ? CombatFlightRegime.HOVER : CombatFlightRegime.INACTIVE,
					false, Vec3.ZERO, 0, 0, 0, 0, false);
		}
	}

	private static void setGlidePose(ServerPlayer player, State state, boolean active) {
		if (state.glidePoseRequested == active) return;
		state.glidePoseRequested = active;
		YsmPresentationRuntime.setCombatGlidePose(player, active);
	}

	public static void clearAll() {
		STATES.clear();
	}

	private static Vec3 sanitizeDir(float x, float y, float z) {
		if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) return Vec3.ZERO;
		Vec3 v = new Vec3(x, y, z);
		return v.lengthSqr() > 1.0E-6 ? v.normalize() : Vec3.ZERO;
	}

	private static State state(ServerPlayer player) {
		return STATES.computeIfAbsent(player.getUUID(), id -> new State());
	}

	private static void sync(ServerPlayer player, CombatFlightRegime regime, boolean hasVelocity, Vec3 velocity,
			int cooldown, int duration, int strafe, int forward, boolean returnToBoost) {
		var packet = new CombatFlightStateToClient(player.getId(), regime, hasVelocity,
				velocity.x, velocity.y, velocity.z, cooldown, duration, strafe, forward, returnToBoost);
		if (regime == CombatFlightRegime.BOOST) packet.setBoost(state(player).boost);
		YoukaisHomecoming.HANDLER.toClientPlayer(packet, player);
	}

	private static double sweepSafeDistance(ServerPlayer player, Vec3 axis, double limit) {
		AABB box = player.getBoundingBox();
		Level level = player.level();
		double best = limit;
		Vec3 dir = axis.normalize();
		for (var shape : level.getBlockCollisions(player, box.expandTowards(dir.scale(limit)))) {
			for (var part : shape.toAabbs()) {
				double t = slabDistance(box, part, dir, limit);
				if (t >= 0.0 && t < best) best = t;
			}
		}
		return Math.max(0.0, Math.min(limit, best - 0.001));
	}

	private static double slabDistance(AABB box, AABB part, Vec3 dir, double limit) {
		double enter = Double.NEGATIVE_INFINITY;
		double exit = Double.POSITIVE_INFINITY;
		double[] lo = {box.minX, box.minY, box.minZ};
		double[] hi = {box.maxX, box.maxY, box.maxZ};
		double[] a = {part.minX, part.minY, part.minZ};
		double[] b = {part.maxX, part.maxY, part.maxZ};
		double[] v = {dir.x, dir.y, dir.z};
		for (int i = 0; i < 3; i++) {
			if (Math.abs(v[i]) < 1.0E-9) {
				if (hi[i] <= a[i] || lo[i] >= b[i]) return -1.0;
			} else {
				double t1 = (a[i] - hi[i]) / v[i];
				double t2 = (b[i] - lo[i]) / v[i];
				enter = Math.max(enter, Math.min(t1, t2));
				exit = Math.min(exit, Math.max(t1, t2));
			}
		}
		return exit > Math.max(0.0, enter) && enter <= limit ? Math.max(0.0, enter) : -1.0;
	}
}
