package dev.xkmc.youkaishomecoming.compat.stg.control;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.client.CombatControlWheelOverlay;
import dev.xkmc.youkaishomecoming.content.entity.flight.PlayerRouteMotion;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import dev.xkmc.youkaishomecoming.mixin.client.LivingEntityFallFlyAccessor;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * Pure combat-flight boost and barrel-roll controller (NO vanilla fallFlying state mutation!).
 * Physics stays 100% locked inside abilities.flying=true via CombatFlightClient#consumeMovement,
 * while CombatGlideRender* mixins and YSMClientCompat emit pure visual glide-pose signals.
 */
@OnlyIn(Dist.CLIENT)
public final class CombatFlightGlideClient {

	private static final KeyMapping BOOST_KEY = new KeyMapping(
			"key.youkaishomecoming.combat_flight_boost",
			KeyConflictContext.IN_GAME,
			InputConstants.Type.KEYSYM,
			GLFW.GLFW_KEY_LEFT_ALT,
			"key.categories.youkaishomecoming"
	);

	private static final double BOOST_DECEL = 0.72;
	private static final double ROLL_DECEL = 0.90;
	private static final double RESIDUAL_EPSILON_SQR = 1.0E-4;

	private static final CombatFlightGlideMath.BoostKeyDetector BOOST_KEY_DETECTOR = new CombatFlightGlideMath.BoostKeyDetector();

	private static CombatFlightRegime regime = CombatFlightRegime.INACTIVE;
	private static long cooldownUntilNanos;
	private static Vec3 boostVelocity = Vec3.ZERO;
	@Nullable private static CombatFlightGlideMath.BoostSettings boostSettings;
	private static Vec3 rollVelocity = Vec3.ZERO;
	private static Vec3 lastSentBoostDir = Vec3.ZERO;

	// Active barrel roll animation state
	private static boolean rollingVisual;
	private static long rollStartNanos;
	private static double rollDurationMs = 450.0;
	private static int rollStrafe;
	private static int rollForward;
	private static float currentRollAngle;
	private static float lastAppliedRoll;
	private static float lastAppliedBank;
	private static boolean dabrDrivingThisRoll;
	private static boolean dabrWasRolling;
	private static float dabrInitialRoll;
	private static float dabrLastRoll;
	private static boolean returnToBoostAfterRoll;

	// Optional reflective DoABarrelRoll bridge
	private static boolean dabrResolved;
	private static boolean dabrRollCheckRegistered;
	@Nullable private static Method dabrIsRolling;
	@Nullable private static Method dabrSetRolling;
	@Nullable private static Method dabrGetRoll;
	@Nullable private static Method dabrSetRoll;
	@Nullable private static Method dabrChangeLook;

	private CombatFlightGlideClient() {}

	public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
		event.register(BOOST_KEY);
	}

	public static CombatFlightRegime getRegime() {
		return regime;
	}

	public static boolean isPoweredGlideActive(@Nullable Player player) {
		return isVisualGlideActive(player);
	}

	/** True whenever the local player should show the horizontal glide pose / elytra_fly animation signal. */
	public static boolean isVisualGlideActive(@Nullable Player player) {
		return player instanceof LocalPlayer && regime.isPoweredGlide();
	}

	public static boolean isBoosting() {
		return regime == CombatFlightRegime.BOOST;
	}

	public static boolean isRolling() {
		return regime == CombatFlightRegime.ROLL || rollingVisual;
	}

	public static float getRollAngleDegrees() {
		return currentRollAngle;
	}

	public static boolean isDrivingDabrCamera() {
		return rollingVisual && dabrDrivingThisRoll && dabrChangeLook != null;
	}

	public static float getCameraRollTilt() {
		if (!rollingVisual || isDrivingDabrCamera()) return 0.0f;
		float maxTilt = YHModConfig.CLIENT.combatFlightRollCameraTilt.get().floatValue();
		int tiltDir = rollStrafe != 0 ? rollStrafe : (rollForward == 0 ? 1 : 0);
		return CombatFlightGlideMath.cameraRollOffset(currentRollAngle, tiltDir, maxTilt);
	}

	/**
	 * Apply native 360-degree body roll/flip rotation inside LivingEntityRenderer#setupRotations.
	 * Works identically on both vanilla PlayerRenderer and OpenYSM CustomPlayerRenderer, and skips
	 * when Do a Barrel Roll is actively driving first-person camera roll to avoid double rotation.
	 */
	public static void applyNativeRollPose(LocalPlayer player, PoseStack pose, boolean vanillaPlayerRenderer) {
		if (!rollingVisual || isDrivingDabrCamera()) return;
		float angle = currentRollAngle;
		if (Math.abs(angle) < 0.01f) return;
		if (rollForward != 0) {
			float pitchAngle = rollForward * angle;
			float bankAngle = (float) (rollStrafe * 45.0 * Math.sin(Math.toRadians(angle)));
			if (vanillaPlayerRenderer) {
				pose.translate(0.0, 0.0, -0.9);
				pose.mulPose(Axis.XP.rotationDegrees(pitchAngle));
				if (Math.abs(bankAngle) > 0.01f) {
					pose.mulPose(Axis.ZP.rotationDegrees(bankAngle));
				}
				pose.translate(0.0, 0.0, 0.9);
			} else {
				pose.translate(0.0, 0.85, 0.0);
				pose.mulPose(Axis.XP.rotationDegrees(pitchAngle));
				if (Math.abs(bankAngle) > 0.01f) {
					pose.mulPose(Axis.ZP.rotationDegrees(bankAngle));
				}
				pose.translate(0.0, -0.85, 0.0);
			}
		} else {
			int spinSign = rollStrafe != 0 ? rollStrafe : 1;
			float rollAngle = spinSign * angle;
			if (vanillaPlayerRenderer) {
				pose.mulPose(Axis.ZP.rotationDegrees(rollAngle));
			} else {
				pose.translate(0.0, 0.85, 0.0);
				pose.mulPose(Axis.ZP.rotationDegrees(rollAngle));
				pose.translate(0.0, -0.85, 0.0);
			}
		}
	}

	public static boolean canUsePoweredGlide(@Nullable Player player) {
		return player instanceof LocalPlayer lp
				&& YHModConfig.COMMON.combatFlightPoweredGlideEnabled.get()
				&& lp.isAlive() && !lp.isSpectator() && !lp.isPassenger()
				&& !lp.onGround() && !lp.isInWaterOrBubble() && !lp.isInLava()
				&& !lp.onClimbable() && !lp.hasEffect(MobEffects.LEVITATION)
				&& !lp.hasEffect(YHEffects.BEATEN.get())
				&& GrazeCapability.HOLDER.get(lp).isInDanmakuCombat()
				&& PlayerRouteMotion.eligible(lp)
				&& !PlayerRouteMotion.controls(lp)
				&& !PlayerRouteMotion.spellOwnsMovement(lp)
				&& lp.getAbilities().mayfly
				&& lp.getAbilities().flying;
	}

	public static void receiveState(CombatFlightStateToClient packet) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || packet.entityId != player.getId()) return;

		CombatFlightRegime next = packet.regime >= 0 && packet.regime < CombatFlightRegime.values().length
				? CombatFlightRegime.values()[packet.regime]
				: CombatFlightRegime.INACTIVE;

		if (packet.cooldownTicks > 0) {
			cooldownUntilNanos = Math.max(cooldownUntilNanos, Util.getNanos() + packet.cooldownTicks * 50_000_000L);
		}

		if (next == CombatFlightRegime.ROLL) {
			returnToBoostAfterRoll = packet.returnToBoost || BOOST_KEY_DETECTOR.isBoostActive();
			if (packet.hasVelocity && Double.isFinite(packet.vx) && Double.isFinite(packet.vy) && Double.isFinite(packet.vz)) {
				rollVelocity = (returnToBoostAfterRoll ? boostVelocity : Vec3.ZERO).add(packet.vx, packet.vy, packet.vz);
			}
			startRollVisual(player, packet.rollStrafe, packet.rollForward, Math.max(100.0, packet.rollDurationTicks * 50.0));
			regime = CombatFlightRegime.ROLL;
		} else if (next == CombatFlightRegime.BOOST) {
			boostSettings = packet.boost();
			stopRollVisual(player, false);
			rollVelocity = Vec3.ZERO;
			regime = (BOOST_KEY_DETECTOR.isBoostActive() || packet.returnToBoost)
					? CombatFlightRegime.BOOST : CombatFlightRegime.INACTIVE;
		} else {
			boostSettings = null;
			stopRollVisual(player, false);
			rollVelocity = Vec3.ZERO;
			regime = CombatFlightRegime.INACTIVE;
		}
	}

	public static void tick() {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null) {
			reset();
			return;
		}

		resolveDabr(player);

		if (!canUsePoweredGlide(player)) {
			if (regime.isPoweredGlide()) {
				sendAction(CombatFlightActionToServer.BOOST_STOP, 0, 0, player, false, Vec3.ZERO);
				regime = CombatFlightRegime.INACTIVE;
				stopRollVisual(player, true);
			}
			boostSettings = null;
			BOOST_KEY_DETECTOR.reset();
			boostVelocity = Vec3.ZERO;
			rollVelocity = Vec3.ZERO;
			lastSentBoostDir = Vec3.ZERO;
			return;
		}

		boolean inputOpen = mc.screen == null && !mc.isPaused() && mc.isWindowActive() && !CombatControlWheelOverlay.isOpen();
		boolean down = inputOpen && isBoostKeyDown(mc);
		int mask = inputOpen ? directionMask(mc) : 0;
		boolean clicked = false;
		while (BOOST_KEY.consumeClick()) {
			clicked = true;
		}

		var result = BOOST_KEY_DETECTOR.update(inputOpen, down, clicked, mask, Util.getNanos(), regime);
		switch (result.action()) {
			case START_BOOST -> requestBoostStart(player);
			case STOP_BOOST -> {
				returnToBoostAfterRoll = false;
				requestBoostStop(player);
			}
			case TRIGGER_ROLL -> requestRoll(player, result.rollStrafe(), result.rollForward(), false);
			case NONE -> {}
		}

		if (regime == CombatFlightRegime.ROLL && BOOST_KEY_DETECTOR.isBoostActive()) {
			returnToBoostAfterRoll = true;
		}

		if (regime.isPoweredGlide()) {
			// Keep visual fallFlyTicks warm for smooth horizontal tilt interpolation (never sets flag 7!).
			primeFallFlyTicks(player, 10);
		}
	}

	/** Called every render frame at START to drive smooth 360-degree roll playback. */
	public static void frame() {
		if (!rollingVisual) return;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || mc.isPaused()) return;
		long now = Util.getNanos();
		double elapsedMs = (now - rollStartNanos) / 1_000_000.0;
		float angle = CombatFlightGlideMath.rollProgressAngle(elapsedMs, rollDurationMs);
		applyRollAngle(player, angle);
		if (elapsedMs >= rollDurationMs) {
			stopRollVisual(player, false);
			rollVelocity = Vec3.ZERO;
			if (regime == CombatFlightRegime.ROLL) {
				// A held key requests boost on the next tick. Only a server reply supplies thrust.
				regime = CombatFlightRegime.INACTIVE;
			}
		}
	}

	/**
	 * Called directly from CombatFlightClient#consumeMovement while inside abilities.flying=true.
	 * Computes boost thrust, barrel-roll burst decay, and smooth release deceleration without ever
	 * leaving hover-flight physics.
	 */
	public static Vec3 computeMovementStep(Minecraft mc, LocalPlayer player, Vec3 hoverStep) {
		if (regime == CombatFlightRegime.ROLL) {
			rollVelocity = CombatFlightGlideMath.rollVelocity(rollVelocity, ROLL_DECEL);
			boostVelocity = rollVelocity;
			return rollVelocity;
		}

		if (regime == CombatFlightRegime.BOOST) {
			if (boostSettings == null) return hoverStep;
			Vec3 desiredDir = computeBoostDirection(mc, player);
			boostVelocity = boostSettings.step(boostVelocity, desiredDir);
			if (desiredDir.distanceToSqr(lastSentBoostDir) > 0.0025) {
				lastSentBoostDir = desiredDir;
				sendAction(CombatFlightActionToServer.BOOST_INPUT, 0, 0, player, true, desiredDir);
			}
			player.setSprinting(true);
			return boostVelocity;
		}

		if (boostVelocity.lengthSqr() > RESIDUAL_EPSILON_SQR) {
			boostVelocity = boostVelocity.scale(BOOST_DECEL);
			if (boostVelocity.lengthSqr() <= RESIDUAL_EPSILON_SQR) {
				boostVelocity = Vec3.ZERO;
			}
			return hoverStep.lengthSqr() > boostVelocity.lengthSqr() ? hoverStep : boostVelocity.add(hoverStep.scale(0.35));
		}

		boostVelocity = Vec3.ZERO;
		return hoverStep;
	}

	/** Compute desired 3D boost direction from pressed keys (pitch-coupled W/S, horizontal A/D, world-Y Space/Shift). */
	private static Vec3 computeBoostDirection(Minecraft mc, LocalPlayer player) {
		float yaw = CombatFlightCameraClient.isAnyBuiltInCameraActive() ? CombatFlightCameraClient.getCameraYaw() : player.getYRot();
		float pitch = CombatFlightCameraClient.isAnyBuiltInCameraActive() ? CombatFlightCameraClient.getCameraPitch() : player.getXRot();
		Vec3 forward3D = CombatFlightCameraMath.forward3D(yaw, pitch);
		Vec3 rightHoriz = CombatFlightCameraMath.rightHorizontal(yaw);
		if (mc.screen == null && !mc.isPaused() && mc.isWindowActive()) {
			var o = mc.options;
			double fwd = (o.keyUp.isDown() ? 1.0 : 0.0) - (o.keyDown.isDown() ? 1.0 : 0.0);
			double left = (o.keyLeft.isDown() ? 1.0 : 0.0) - (o.keyRight.isDown() ? 1.0 : 0.0);
			int lift = (o.keyJump.isDown() ? 1 : 0) - (o.keyShift.isDown() ? 1 : 0);
			if (boostSettings != null) return boostSettings.direction(forward3D, rightHoriz, fwd, left, lift);
			Vec3 keyDir = CombatFlightMotion.keyboardInput3D(forward3D, rightHoriz, fwd, left, lift);
			if (keyDir.lengthSqr() > 1.0E-6) {
				return keyDir.normalize();
			}
		}
		// Bare Alt with no direction key cruises smoothly forward along camera direction.
		return forward3D.normalize();
	}

	public static boolean requestBoostStart(LocalPlayer player) {
		if (!canUsePoweredGlide(player) || regime.isPoweredGlide()) return false;
		boostSettings = null;
		Minecraft mc = Minecraft.getInstance();
		Vec3 desiredDir = computeBoostDirection(mc, player);
		lastSentBoostDir = desiredDir;
		regime = CombatFlightRegime.BOOST;
		primeFallFlyTicks(player, 10);
		sendAction(CombatFlightActionToServer.BOOST_START, 0, 0, player, true, desiredDir);
		return true;
	}

	public static void requestBoostStop(LocalPlayer player) {
		boostSettings = null;
		lastSentBoostDir = Vec3.ZERO;
		sendAction(CombatFlightActionToServer.BOOST_STOP, 0, 0, player, false, Vec3.ZERO);
		if (regime == CombatFlightRegime.BOOST) {
			regime = CombatFlightRegime.INACTIVE;
		}
	}

	public static boolean requestRoll(LocalPlayer player, int strafe, int forward, boolean returnToBoost) {
		if (!canUsePoweredGlide(player) || Util.getNanos() < cooldownUntilNanos) return false;
		strafe = Mth.clamp(strafe, -1, 1);
		forward = Mth.clamp(forward, -1, 1);
		float yaw = CombatFlightCameraClient.isAnyBuiltInCameraActive() ? CombatFlightCameraClient.getCameraYaw() : player.getYRot();
		float pitch = CombatFlightCameraClient.isAnyBuiltInCameraActive() ? CombatFlightCameraClient.getCameraPitch() : player.getXRot();
		float roll = readDabrRoll(player);
		YoukaisHomecoming.HANDLER.toServer(new CombatFlightActionToServer(
				CombatFlightActionToServer.ROLL_REQUEST, strafe, forward, yaw, pitch, roll, returnToBoost));
		cooldownUntilNanos = Util.getNanos() + YHModConfig.COMMON.combatFlightRollCooldownTicks.get() * 50_000_000L;
		returnToBoostAfterRoll = returnToBoost;
		return true;
	}

	public static void primeFallFlyTicks(LocalPlayer player, int minTicks) {
		if (player instanceof LivingEntityFallFlyAccessor accessor && player.getFallFlyingTicks() < minTicks) {
			accessor.yh$setFallFlyTicks(minTicks);
		}
	}

	private static void sendAction(int action, int strafe, int forward, LocalPlayer player, boolean returnToBoost, Vec3 dir) {
		float yaw = CombatFlightCameraClient.isAnyBuiltInCameraActive() ? CombatFlightCameraClient.getCameraYaw() : player.getYRot();
		float pitch = CombatFlightCameraClient.isAnyBuiltInCameraActive() ? CombatFlightCameraClient.getCameraPitch() : player.getXRot();
		YoukaisHomecoming.HANDLER.toServer(new CombatFlightActionToServer(
				action, strafe, forward, yaw, pitch, readDabrRoll(player), returnToBoost,
				(float) dir.x, (float) dir.y, (float) dir.z));
	}

	private static void startRollVisual(LocalPlayer player, int strafe, int forward, double durationMs) {
		stopRollVisual(player, true);
		resolveDabr(player);
		rollingVisual = true;
		rollStartNanos = Util.getNanos();
		rollDurationMs = durationMs;
		rollStrafe = strafe;
		rollForward = forward;
		currentRollAngle = 0.0f;
		lastAppliedRoll = 0.0f;
		lastAppliedBank = 0.0f;
		// Drive DABR's 360-degree camera roll only in first person; built-in third-person cameras use native body roll.
		dabrDrivingThisRoll = dabrChangeLook != null && !CombatFlightCameraClient.isAnyBuiltInCameraActive();
		dabrWasRolling = dabrDrivingThisRoll && readDabrIsRolling(player);
		dabrInitialRoll = dabrDrivingThisRoll ? readDabrRoll(player) : 0.0f;
		dabrLastRoll = dabrInitialRoll;
	}

	private static void applyRollAngle(LocalPlayer player, float angle) {
		float delta = angle - lastAppliedRoll;
		currentRollAngle = angle;
		lastAppliedRoll = angle;
		if (dabrDrivingThisRoll && dabrChangeLook != null && dabrSetRoll != null && dabrSetRolling != null) {
			try {
				if (!readDabrIsRolling(player)) {
					dabrSetRoll.invoke(player, dabrLastRoll);
					dabrSetRolling.invoke(player, true);
				}
				int spinSign = rollStrafe != 0 ? rollStrafe : 1;
				if (rollForward != 0) {
					float bank = (float) (-rollStrafe * 45.0 * Math.sin(Math.toRadians(angle)));
					dabrChangeLook.invoke(player, 0.0f, 0.0f, -lastAppliedBank / 0.15f);
					dabrChangeLook.invoke(player, -rollForward * delta / 0.15f, 0.0f, bank / 0.15f);
					lastAppliedBank = bank;
				} else {
					dabrChangeLook.invoke(player, 0.0f, 0.0f, -spinSign * delta / 0.15f);
				}
				dabrLastRoll = readDabrRoll(player);
			} catch (ReflectiveOperationException ignored) {}
		}
	}

	private static void stopRollVisual(LocalPlayer player, boolean interrupted) {
		if (!rollingVisual) return;
		rollingVisual = false;
		if (dabrDrivingThisRoll && dabrChangeLook != null && dabrSetRoll != null && dabrSetRolling != null) {
			try {
				if (interrupted && lastAppliedRoll != 0.0f) {
					float back = -lastAppliedRoll;
					int spinSign = rollStrafe != 0 ? rollStrafe : 1;
					if (rollForward != 0) {
						dabrChangeLook.invoke(player, 0.0f, 0.0f, -lastAppliedBank / 0.15f);
						dabrChangeLook.invoke(player, -rollForward * back / 0.15f, 0.0f, 0.0f);
					} else {
						dabrChangeLook.invoke(player, 0.0f, 0.0f, -spinSign * back / 0.15f);
					}
				}
				if (!dabrWasRolling) {
					dabrSetRoll.invoke(player, dabrInitialRoll);
					dabrSetRolling.invoke(player, false);
				}
			} catch (ReflectiveOperationException ignored) {}
		}
		dabrDrivingThisRoll = false;
		currentRollAngle = 0.0f;
		lastAppliedRoll = 0.0f;
		lastAppliedBank = 0.0f;
		rollStrafe = 0;
		rollForward = 0;
	}

	private static void resolveDabr(LocalPlayer player) {
		if (dabrResolved) return;
		dabrResolved = true;
		try {
			Class<?> iface = Class.forName("nl.enjarai.doabarrelroll.api.RollEntity");
			if (iface.isInstance(player)) {
				dabrIsRolling = iface.getMethod("doABarrelRoll$isRolling");
				dabrSetRolling = iface.getMethod("doABarrelRoll$setRolling", boolean.class);
				dabrGetRoll = iface.getMethod("doABarrelRoll$getRoll");
				dabrSetRoll = iface.getMethod("doABarrelRoll$setRoll", float.class);
				dabrChangeLook = iface.getMethod("doABarrelRoll$changeElytraLook", float.class, float.class, float.class);
				registerDabrShouldRollHook();
			}
		} catch (ClassNotFoundException ignored) {
		} catch (ReflectiveOperationException ex) {
			YoukaisHomecoming.LOGGER.warn("Failed to initialize Do a Barrel Roll combat-flight bridge", ex);
		}
	}

	private static void registerDabrShouldRollHook() {
		if (dabrRollCheckRegistered) return;
		dabrRollCheckRegistered = true;
		try {
			Class<?> rollEvents = Class.forName("nl.enjarai.doabarrelroll.api.event.RollEvents");
			Class<?> checkIface = Class.forName("nl.enjarai.doabarrelroll.api.event.RollEvents$ShouldRollCheckEvent");
			Field shouldRollField = rollEvents.getField("SHOULD_ROLL_CHECK");
			Object shouldRollEvent = shouldRollField.get(null);
			Method registerMethod = shouldRollEvent.getClass().getMethod("register", Object.class);
			Object listener = Proxy.newProxyInstance(
					checkIface.getClassLoader(),
					new Class<?>[]{checkIface},
					(proxy, method, args) -> {
						String name = method.getName();
						if ("shouldRoll".equals(name)) return isDrivingDabrCamera();
						if ("equals".equals(name)) return proxy == args[0];
						if ("hashCode".equals(name)) return System.identityHashCode(proxy);
						if ("toString".equals(name)) return "YoukaisHomecoming$DabrRollCheck";
						return null;
					}
			);
			registerMethod.invoke(shouldRollEvent, listener);
			YoukaisHomecoming.LOGGER.info("Registered Do a Barrel Roll combat-flight roll hook.");
		} catch (ClassNotFoundException ignored) {
		} catch (ReflectiveOperationException ex) {
			YoukaisHomecoming.LOGGER.warn("Failed to register Do a Barrel Roll roll hook", ex);
		}
	}

	private static boolean readDabrIsRolling(LocalPlayer player) {
		resolveDabr(player);
		if (dabrIsRolling == null) return false;
		try {
			return (Boolean) dabrIsRolling.invoke(player);
		} catch (ReflectiveOperationException ignored) {
			return false;
		}
	}

	private static float readDabrRoll(LocalPlayer player) {
		resolveDabr(player);
		if (dabrGetRoll == null) return 0.0f;
		try {
			return (Float) dabrGetRoll.invoke(player);
		} catch (ReflectiveOperationException ignored) {
			return 0.0f;
		}
	}

	private static boolean isBoostKeyDown(Minecraft mc) {
		if (mc.getWindow() != null) {
			InputConstants.Key binding = BOOST_KEY.getKey();
			int code = binding.getValue();
			if (code != GLFW.GLFW_KEY_UNKNOWN) {
				long handle = mc.getWindow().getWindow();
				if (binding.getType() == InputConstants.Type.KEYSYM) {
					return InputConstants.isKeyDown(handle, code);
				}
				if (binding.getType() == InputConstants.Type.MOUSE) {
					return GLFW.glfwGetMouseButton(handle, code) == GLFW.GLFW_PRESS;
				}
			}
		}
		return BOOST_KEY.isDown();
	}

	private static int directionMask(Minecraft mc) {
		var o = mc.options;
		return (o.keyUp.isDown() ? 1 : 0)
				| (o.keyDown.isDown() ? 2 : 0)
				| (o.keyLeft.isDown() ? 4 : 0)
				| (o.keyRight.isDown() ? 8 : 0);
	}

	public static void reset() {
		boostSettings = null;
		regime = CombatFlightRegime.INACTIVE;
		BOOST_KEY_DETECTOR.reset();
		boostVelocity = Vec3.ZERO;
		rollVelocity = Vec3.ZERO;
		lastSentBoostDir = Vec3.ZERO;
		cooldownUntilNanos = 0L;
		rollingVisual = false;
		dabrDrivingThisRoll = false;
		rollStartNanos = 0L;
		currentRollAngle = 0.0f;
		lastAppliedRoll = 0.0f;
		lastAppliedBank = 0.0f;
		rollStrafe = 0;
		rollForward = 0;
		returnToBoostAfterRoll = false;
	}
}
