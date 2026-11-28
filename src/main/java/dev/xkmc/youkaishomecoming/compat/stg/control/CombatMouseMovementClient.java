package dev.xkmc.youkaishomecoming.compat.stg.control;

import com.mojang.blaze3d.platform.InputConstants;
import dev.xkmc.youkaishomecoming.compat.stg.event.ClassicControlModeEvent;
import dev.xkmc.youkaishomecoming.compat.stg.event.MouseMovementModeEvent;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.client.SpellTargetLockClient;
import dev.xkmc.youkaishomecoming.content.effect.BeatenEffect;
import dev.xkmc.youkaishomecoming.content.effect.FloatingMovement;
import dev.xkmc.youkaishomecoming.content.entity.flight.PlayerRouteMotion;
import dev.xkmc.youkaishomecoming.init.data.YHLangData;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.common.MinecraftForge;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.HashSet;
import java.util.Set;

/**
 * Camera-relative mouse displacement controller for danmaku combat.
 * Supports OFF (free look), HORIZONTAL (XZ planar), and VERTICAL (XY screen-plane) modes.
 * Never steals camera ownership from external camera mods such as CMDCam.
 */
@OnlyIn(Dist.CLIENT)
public final class CombatMouseMovementClient {

	private static final Vec3 WORLD_UP = new Vec3(0, 1, 0);
	private static final double NATIVE_FLIGHT_SCALE = 3.0;
	private static final double MIN_MOUSE_EPSILON = 0.01;
	private static final long MODE_BADGE_NANOS = 1_100_000_000L;
	private static final String KEY_CATEGORY = "key.categories.youkaishomecoming";

	private static final KeyMapping CYCLE_MOUSE_MODE = new KeyMapping(
			"key.youkaishomecoming.mouse_move_cycle",
			KeyConflictContext.IN_GAME,
			InputConstants.Type.KEYSYM,
			GLFW.GLFW_KEY_SEMICOLON,
			KEY_CATEGORY
	);

	private static final Set<String> SUPPRESSION_SOURCES = new HashSet<>();

	private static MouseMovementMode requestedMode = MouseMovementMode.OFF;
	private static MouseMovementMode modernSavedMode = MouseMovementMode.OFF;
	private static MouseMovementMode lastPublishedRequested = MouseMovementMode.OFF;
	private static MouseMovementMode lastPublishedEffective = MouseMovementMode.OFF;
	@Nullable private static MouseMovementMode flightMode;

	private static double accumulatedMouseX;
	private static double accumulatedMouseY;
	private static boolean hasMouseInput;
	private static int activeMoveGraceTicks;
	private static double lockOnDistance = -1.0;
	@Nullable
	private static LivingEntity lastDistanceTarget;
	private static boolean groundFallbackNotified;
	private static long lastModeBadgeNanos;

	private CombatMouseMovementClient() {
	}

	public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
		event.register(CYCLE_MOUSE_MODE);
	}

	public static MouseMovementMode getRequestedMode() {
		return CombatFlightClient.isFlyingInCombat(Minecraft.getInstance().player) ? getFlightMode() : requestedMode;
	}

	public static MouseMovementMode getFlightMode() {
		return flightMode == null ? requestedMode : flightMode;
	}

	public static void setFlightMode(MouseMovementMode mode) {
		Player player = Minecraft.getInstance().player;
		if (!CombatFlightClient.isFlyingInCombat(player)) {
			flightMode = mode;
			return;
		}
		if (getFlightMode() != mode) lastModeBadgeNanos = Util.getNanos();
		flightMode = mode;
		clearAccumulatedInput();
		updateLockOnDistance(player);
		publishIfChanged(player);
	}

	public static MouseMovementMode getEffectiveMode() {
		Minecraft mc = Minecraft.getInstance();
		return computeEffectiveMode(mc.player);
	}

	public static boolean isActivelyMoving() {
		return activeMoveGraceTicks > 0;
	}

	public static void setSuppressed(String source, boolean suppressed) {
		if (source == null || source.isBlank()) return;
		if (suppressed) {
			SUPPRESSION_SOURCES.add(source);
			clearAccumulatedInput();
		} else {
			SUPPRESSION_SOURCES.remove(source);
		}
	}

	public static boolean isSuppressed() {
		if (!SUPPRESSION_SOURCES.isEmpty()) return true;
		Minecraft mc = Minecraft.getInstance();
		if (YHModConfig.CLIENT.combatMouseYieldOnMiddleButton.get() && mc.getWindow() != null) {
			long handle = mc.getWindow().getWindow();
			if (GLFW.glfwGetMouseButton(handle, GLFW.GLFW_MOUSE_BUTTON_MIDDLE) == GLFW.GLFW_PRESS) {
				return true;
			}
		}
		return false;
	}

	/** Sets the requested mouse movement mode; optionally announces to player and triggers HUD badge. */
	public static boolean setMode(MouseMovementMode next, boolean announce) {
		if (next == null) return false;
		Minecraft mc = Minecraft.getInstance();
		Player player = mc.player;
		if (CombatFlightClient.isFlyingInCombat(player)) {
			setFlightMode(next);
			return true;
		}
		return setLegacyMode(next, announce);
	}

	private static boolean setLegacyMode(MouseMovementMode next, boolean announce) {
		Player player = Minecraft.getInstance().player;
		boolean changed = requestedMode != next;
		requestedMode = next;
		if (!ClassicControlClient.isEnabled()) {
			modernSavedMode = next;
		}
		groundFallbackNotified = false;
		clearAccumulatedInput();
		if (next == MouseMovementMode.VERTICAL) {
			updateLockOnDistance(player);
		} else {
			lockOnDistance = -1.0;
		}
		publishIfChanged(player);
		if (announce && player != null && isInDanmakuCombat(player)) {
			lastModeBadgeNanos = Util.getNanos();
			if (YHModConfig.CLIENT.combatControlNoticesEnabled.get()) {
				if (next == MouseMovementMode.VERTICAL && !hasAirborneControl(player)) {
					groundFallbackNotified = true;
					player.displayClientMessage(YHLangData.COMBAT_MOUSE_VERTICAL_GROUND_FALLBACK.get(), true);
				} else {
					Component msg = switch (next) {
						case OFF -> YHLangData.COMBAT_MOUSE_MODE_OFF.get();
						case HORIZONTAL -> YHLangData.COMBAT_MOUSE_MODE_HORIZONTAL.get();
						case VERTICAL -> YHLangData.COMBAT_MOUSE_MODE_VERTICAL.get();
					};
					player.displayClientMessage(msg, true);
				}
			}
		} else if (changed && player != null && isInDanmakuCombat(player)) {
			lastModeBadgeNanos = Util.getNanos();
		}
		return true;
	}

	/** Invoked when ClassicControlModeEvent transitions between modern and classic. */
	public static void onClassicControlChanged(ClassicControlModeEvent event) {
		if (event.isClassic()) {
			if (YHModConfig.CLIENT.combatClassicAutoHorizontalMouse.get()
					&& requestedMode == MouseMovementMode.OFF) {
				setLegacyMode(MouseMovementMode.HORIZONTAL, false);
			} else {
				publishIfChanged(Minecraft.getInstance().player);
			}
		} else {
			if (requestedMode != modernSavedMode) {
				setLegacyMode(modernSavedMode, false);
			} else {
				publishIfChanged(Minecraft.getInstance().player);
			}
		}
	}

	/** Called from CombatMouseHandlerMixin during MouseHandler.turnPlayer. */
	public static boolean handleMouseDelta(@Nullable Player player, double deltaX, double deltaY) {
		Minecraft mc = Minecraft.getInstance();
		if (!canMoveWithMouse(mc, player)) {
			return false;
		}
		double normalizedY = mc.options.invertYMouse().get() ? -deltaY : deltaY;
		accumulatedMouseX += deltaX;
		accumulatedMouseY += normalizedY;
		hasMouseInput = true;
		return true;
	}

	public static void tickEnd() {
		Minecraft mc = Minecraft.getInstance();
		Player player = mc.player;
		if (activeMoveGraceTicks > 0) activeMoveGraceTicks--;

		if (player == null || mc.level == null || !isInDanmakuCombat(player)) {
			drainCycleClicks();
			clearAccumulatedInput();
			lockOnDistance = -1.0;
			lastDistanceTarget = null;
			groundFallbackNotified = false;
			publishIfChanged(player);
			return;
		}

		if (mc.screen == null && !mc.isPaused() && mc.isWindowActive()) {
			while (CYCLE_MOUSE_MODE.consumeClick()) {
				setMode(getRequestedMode().next(), true);
			}
		} else {
			drainCycleClicks();
		}

		LivingEntity locked = SpellTargetLockClient.lockedTarget();
		if (locked != lastDistanceTarget) {
			lastDistanceTarget = locked;
			updateLockOnDistance(player);
		} else if (isManualDirectionalInputActive(mc)) {
			updateLockOnDistance(player);
		}

		publishIfChanged(player);

		if (CombatFlightClient.isFlyingInCombat(player)) {
			if (!canMoveWithMouse(mc, player)) clearAccumulatedInput();
			return;
		}
		if (!canMoveWithMouse(mc, player) || !hasMouseInput) {
			clearAccumulatedInput();
			return;
		}

		MouseMovementMode effective = computeEffectiveMode(player);
		if (effective == MouseMovementMode.OFF) {
			clearAccumulatedInput();
			return;
		}

		applyDisplacement(mc, player, effective);
		clearAccumulatedInput();
	}

	public static float getModeBadgeAlpha() {
		if (lastModeBadgeNanos <= 0L) return 0f;
		long elapsed = Util.getNanos() - lastModeBadgeNanos;
		if (elapsed < 0L || elapsed >= MODE_BADGE_NANOS) return 0f;
		float progress = (float) elapsed / (float) MODE_BADGE_NANOS;
		if (progress < 0.65f) return 1.0f;
		return Mth.clamp(1.0f - (progress - 0.65f) / 0.35f, 0f, 1f);
	}

	public static void reset() {
		SUPPRESSION_SOURCES.clear();
		requestedMode = MouseMovementMode.OFF;
		modernSavedMode = MouseMovementMode.OFF;
		flightMode = null;
		clearAccumulatedInput();
		activeMoveGraceTicks = 0;
		lockOnDistance = -1.0;
		lastDistanceTarget = null;
		groundFallbackNotified = false;
		lastModeBadgeNanos = 0L;
		drainCycleClicks();
		publishIfChanged(null);
	}

	public static boolean isInDanmakuCombat(@Nullable Player player) {
		return player != null && player.isAlive() && !player.isSpectator()
				&& GrazeCapability.HOLDER.get(player).isInDanmakuCombat();
	}

	public static boolean hasAirborneControl(@Nullable Player player) {
		return player != null && (player.getAbilities().flying || FloatingMovement.allowsHover(player));
	}

	public static MouseMovementMode computeEffectiveMode(@Nullable Player player) {
		if (CombatFlightClient.isFlyingInCombat(player)) return getFlightMode();
		if (!isInDanmakuCombat(player) || requestedMode == MouseMovementMode.OFF) {
			return MouseMovementMode.OFF;
		}
		if (requestedMode == MouseMovementMode.VERTICAL && !hasAirborneControl(player)) {
			return MouseMovementMode.HORIZONTAL;
		}
		return requestedMode;
	}

	private static boolean canMoveWithMouse(Minecraft mc, @Nullable Player player) {
		if (player == null || mc.level == null || mc.isPaused() || mc.screen != null
				|| !mc.isWindowActive() || !mc.mouseHandler.isMouseGrabbed()) {
			return false;
		}
		if (!isInDanmakuCombat(player) || computeEffectiveMode(player) == MouseMovementMode.OFF) return false;
		if (CombatFlightClient.isFlyingInCombat(player) && !CombatFlightClient.usesManualFlight(player)) return false;
		if (isSuppressed()) return false;
		if (PlayerRouteMotion.controls(player) || BeatenEffect.shouldForcePlayerCrawl(player)) return false;
		return true;
	}

	static Vec3 consumeFlightInput(Minecraft mc, Player player) {
		double x = accumulatedMouseX;
		double y = accumulatedMouseY;
		clearAccumulatedInput();
		if (!canMoveWithMouse(mc, player)) return Vec3.ZERO;
		double length = Math.hypot(x, y) * YHModConfig.CLIENT.combatMouseSensitivity.get();
		if (length <= MIN_MOUSE_EPSILON) return Vec3.ZERO;
		activeMoveGraceTicks = 3;
		return computeDirection(mc, player, getFlightMode(), x, y).scale(Math.min(1, length));
	}

	private static void applyDisplacement(Minecraft mc, Player player, MouseMovementMode effective) {
		double sensitivity = YHModConfig.CLIENT.combatMouseSensitivity.get();
		double focusScale = ClassicControlClient.isFocusHeld()
				? YHModConfig.CLIENT.classicControlLowSpeedMultiplier.get()
				: 1.0;
		double moveX = accumulatedMouseX * sensitivity * focusScale;
		double moveY = accumulatedMouseY * sensitivity * focusScale;
		double moveLength = Math.hypot(moveX, moveY);
		if (moveLength <= MIN_MOUSE_EPSILON) {
			return;
		}

		boolean airborne = hasAirborneControl(player);
		Vec3 direction = computeDirection(mc, player, effective, moveX, moveY);
		if (direction.lengthSqr() < 1.0E-8) {
			return;
		}

		float baseFlySpeed = Math.max(0.05f, player.getAbilities().getFlyingSpeed());
		if (airborne) {
			double speedMul = YHModConfig.CLIENT.combatMouseFlyingSpeedMultiplier.get() * focusScale;
			double scale = YHModConfig.CLIENT.combatMouseFlyingMovementScale.get();
			double maxMove = baseFlySpeed * speedMul;
			boolean vertical = effective == MouseMovementMode.VERTICAL;
			LivingEntity locked = SpellTargetLockClient.lockedTarget();

			if (YHModConfig.CLIENT.combatMouseControlStyle.get() == MouseMovementMode.ControlStyle.SMOOTH_LEGACY) {
				double speed = Math.min(moveLength, maxMove) * scale;
				Vec3 velocity = player.getDeltaMovement().add(direction.scale(speed));
				if (vertical && locked != null && shouldMaintainLockDistance(mc, player, locked)) {
					velocity = applyLockDistanceCorrection(player, locked, velocity, maxMove * scale);
				}
				double maxTotal = maxMove * 2.0;
				if (velocity.length() > maxTotal) {
					velocity = velocity.normalize().scale(maxTotal);
				}
				player.setDeltaMovement(velocity);
			} else {
				double stepScale = scale * NATIVE_FLIGHT_SCALE;
				double dist = Math.min(moveLength, maxMove) * stepScale;
				Vec3 movement = direction.scale(dist);
				if (vertical && locked != null && shouldMaintainLockDistance(mc, player, locked)) {
					movement = applyLockDistanceCorrection(player, locked, movement, maxMove * stepScale);
					double maxStep = maxMove * stepScale;
					if (movement.length() > maxStep) {
						movement = movement.normalize().scale(maxStep);
					}
				}
				if (movement.lengthSqr() >= 1.0E-8) {
					player.move(MoverType.SELF, movement);
				}
			}
		} else {
			double speedMul = YHModConfig.CLIENT.combatMouseGroundSpeedMultiplier.get() * focusScale;
			double scale = YHModConfig.CLIENT.combatMouseGroundMovementScale.get();
			double maxMove = baseFlySpeed * speedMul;
			double dist = Math.min(moveLength, maxMove) * scale;
			Vec3 movement = direction.scale(dist);
			if (movement.lengthSqr() >= 1.0E-8) {
				player.move(MoverType.SELF, movement);
			}
		}

		activeMoveGraceTicks = 3;
	}

	private static Vec3 computeDirection(Minecraft mc, Player player, MouseMovementMode effective,
										 double moveX, double moveY) {
		LivingEntity locked = SpellTargetLockClient.lockedTarget();
		if (effective == MouseMovementMode.VERTICAL
				&& YHModConfig.CLIENT.combatMouseSphericalVertical.get()
				&& locked != null) {
			return computeSphericalDirection(mc, player, locked, moveX, moveY);
		}

		Vec3 forward = getCameraHorizontalForward(mc, player);
		Vec3 right = forward.cross(WORLD_UP);
		if (right.lengthSqr() < 1.0E-6) {
			right = new Vec3(1, 0, 0);
		} else {
			right = right.normalize();
		}

		Vec3 combined = effective == MouseMovementMode.VERTICAL
				? right.scale(moveX).add(WORLD_UP.scale(-moveY))
				: right.scale(moveX).add(forward.scale(-moveY));
		return combined.lengthSqr() < 1.0E-8 ? Vec3.ZERO : combined.normalize();
	}

	private static Vec3 computeSphericalDirection(Minecraft mc, Player player, LivingEntity locked,
												  double moveX, double moveY) {
		Vec3 targetCenter = locked.getEyePosition();
		Vec3 playerPoint = player.getEyePosition();
		Vec3 radius = playerPoint.subtract(targetCenter);
		double dist = radius.length();
		if (dist < 1.0E-4) return Vec3.ZERO;
		if (lockOnDistance <= 0) lockOnDistance = dist;

		Vec3 radial = radius.scale(1.0 / dist);
		Vec3 horizTangent = WORLD_UP.cross(radial);
		if (horizTangent.lengthSqr() < 1.0E-6) {
			Vec3 forward = getCameraHorizontalForward(mc, player);
			horizTangent = forward.cross(WORLD_UP);
		}
		if (horizTangent.lengthSqr() < 1.0E-6) return Vec3.ZERO;
		horizTangent = horizTangent.normalize();

		Vec3 vertTangent = WORLD_UP.subtract(radial.scale(WORLD_UP.dot(radial)));
		if (vertTangent.lengthSqr() < 1.0E-6) {
			vertTangent = radial.cross(horizTangent);
		}
		if (vertTangent.lengthSqr() < 1.0E-6) return Vec3.ZERO;
		vertTangent = vertTangent.normalize();

		Vec3 combined = horizTangent.scale(moveX).add(vertTangent.scale(-moveY));
		return combined.lengthSqr() < 1.0E-8 ? Vec3.ZERO : combined.normalize();
	}

	/**
	 * Derives horizontal forward directly from the rendered MainCamera so mouse up always maps
	 * to screen-up regardless of CMDCam overhead pitch, yaw offset, or smooth tracking.
	 */
	static Vec3 getCameraHorizontalForward(Minecraft mc, Player player) {
		Camera camera = mc.gameRenderer.getMainCamera();
		if (camera != null) {
			Vector3f look = camera.getLookVector();
			Vec3 horiz = new Vec3(look.x(), 0, look.z());
			if (horiz.lengthSqr() > 1.0E-4) {
				return horiz.normalize();
			}
			// Pure top-down view: camera up vector defines screen-up on XZ plane.
			Vector3f up = camera.getUpVector();
			Vec3 upHoriz = new Vec3(up.x(), 0, up.z());
			if (upHoriz.lengthSqr() > 1.0E-4) {
				return upHoriz.normalize();
			}
		}
		double yawRad = Math.toRadians(player.getYRot());
		return new Vec3(-Math.sin(yawRad), 0, Math.cos(yawRad)).normalize();
	}

	private static boolean shouldMaintainLockDistance(Minecraft mc, Player player, LivingEntity locked) {
		if (!YHModConfig.CLIENT.combatMouseMaintainLockDistance.get() || locked == null) return false;
		if (isManualDirectionalInputActive(mc)) {
			updateLockOnDistance(player);
			return false;
		}
		if (lockOnDistance <= 0) {
			updateLockOnDistance(player);
		}
		return lockOnDistance > 0;
	}

	private static Vec3 applyLockDistanceCorrection(Player player, LivingEntity locked, Vec3 velocity, double maxCorrection) {
		Vec3 radius = player.getEyePosition().subtract(locked.getEyePosition());
		double currentDist = radius.length();
		if (currentDist < 1.0E-4 || lockOnDistance <= 0) return velocity;
		Vec3 radial = radius.scale(1.0 / currentDist);
		Vec3 tangential = velocity.subtract(radial.scale(velocity.dot(radial)));
		double error = currentDist - lockOnDistance;
		double limit = Math.max(0.02, maxCorrection);
		double correction = Mth.clamp(error * 0.25, -limit, limit);
		return tangential.add(radial.scale(-correction));
	}

	private static void updateLockOnDistance(@Nullable Player player) {
		LivingEntity locked = SpellTargetLockClient.lockedTarget();
		if (player != null && locked != null && locked.isAlive()) {
			lockOnDistance = player.getEyePosition().distanceTo(locked.getEyePosition());
		} else {
			lockOnDistance = -1.0;
		}
	}

	private static boolean isManualDirectionalInputActive(Minecraft mc) {
		return mc.options.keyUp.isDown()
				|| mc.options.keyDown.isDown()
				|| mc.options.keyLeft.isDown()
				|| mc.options.keyRight.isDown()
				|| ClassicControlClient.isDirectionalKeyHeld();
	}

	private static void publishIfChanged(@Nullable Player player) {
		MouseMovementMode effective = computeEffectiveMode(player);
		MouseMovementMode requested = player == null ? requestedMode : getRequestedMode();
		if (requested != lastPublishedRequested || effective != lastPublishedEffective) {
			MouseMovementMode prevEffective = lastPublishedEffective;
			lastPublishedRequested = requested;
			lastPublishedEffective = effective;
			MinecraftForge.EVENT_BUS.post(new MouseMovementModeEvent(prevEffective, requested, effective));
		}
	}

	static void clearAccumulatedInput() {
		accumulatedMouseX = 0.0;
		accumulatedMouseY = 0.0;
		hasMouseInput = false;
	}

	private static void drainCycleClicks() {
		while (CYCLE_MOUSE_MODE.consumeClick()) {}
	}
}
