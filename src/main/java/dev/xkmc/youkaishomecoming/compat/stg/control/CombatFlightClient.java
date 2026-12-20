package dev.xkmc.youkaishomecoming.compat.stg.control;

import dev.xkmc.youkaishomecoming.compat.stg.event.CombatFlightCameraPresetEvent;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.client.CombatControlWheelOverlay;
import dev.xkmc.youkaishomecoming.content.client.SpellTargetLockClient;
import dev.xkmc.youkaishomecoming.content.entity.flight.PlayerRouteMotion;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import org.jetbrains.annotations.Nullable;

public final class CombatFlightClient {

	public static final ResourceLocation FIRST_PERSON_PRESET = new ResourceLocation("youkaishomecoming", "first_person");

	@Nullable private static Boolean classicLayoutOverride;
	@Nullable private static ResourceLocation cameraPreset;
	@Nullable private static ResourceLocation effectiveCameraPreset;
	private static boolean omnidirectionalSprintActive;

	private CombatFlightClient() {}

	public static boolean isFlyingInCombat(@Nullable Player player) {
		return player instanceof LocalPlayer && player.getAbilities().flying && !player.onGround()
				&& PlayerRouteMotion.eligible(player) && GrazeCapability.HOLDER.get(player).isInDanmakuCombat();
	}

	/** True during HOVER, BOOST, or ROLL inside danmaku combat (camera & F5 wheel stay seamless). */
	public static boolean isActiveInCombat(@Nullable Player player) {
		return (isFlyingInCombat(player) || CombatFlightGlideClient.isPoweredGlideActive(player))
				&& !PlayerRouteMotion.controls(player) && !PlayerRouteMotion.spellOwnsMovement(player);
	}

	public static boolean isOmnidirectionalSprintActive(@Nullable Player player) {
		return omnidirectionalSprintActive && isActiveInCombat(player);
	}

	public static boolean usesManualFlight(@Nullable Player player) {
		return isFlyingInCombat(player) && !PlayerRouteMotion.controls(player)
				&& !PlayerRouteMotion.spellOwnsMovement(player);
	}

	public static boolean isClassicLayout() {
		Minecraft mc = Minecraft.getInstance();
		if (classicLayoutOverride != null) return classicLayoutOverride;
		return mc != null && usesManualFlight(mc.player)
				? isClassicLayout(mc, mc.player.input) : ClassicControlClient.isEnabled();
	}

	private static boolean isClassicLayout(Minecraft mc, Input input) {
		if (classicLayoutOverride != null) return classicLayoutOverride;
		// Forge input flags also reflect camera scripts that consume WASD while panning.
		boolean wasdHeld = input.up || input.down || input.left || input.right;
		return CombatFlightMotion.usesClassicKeys(ClassicControlClient.isArrowHeld(mc), wasdHeld,
				ClassicControlClient.isClassicLiftHeld(mc), CombatMouseMovementClient.getFlightMode() != MouseMovementMode.OFF);
	}

	public static boolean hasKeyboardLayoutOverride() {
		return classicLayoutOverride != null;
	}

	public static void setClassicLayout(@Nullable Boolean classic) {
		classicLayoutOverride = classic;
	}

	static void applyKeyboardInput(Minecraft mc, Input input) {
		if (isClassicLayout(mc, input)) {
			ClassicControlClient.applyFlightInput(mc, input, classicLayoutOverride == null);
		}
	}

	@Nullable
	public static ResourceLocation cameraPreset() {
		return isActiveInCombat(Minecraft.getInstance().player) ? cameraPreset : null;
	}

	public static void setCameraPreset(@Nullable ResourceLocation preset) {
		cameraPreset = preset;
		publishCameraPreset();
	}

	public static void applyPreset(MouseMovementMode mouse, @Nullable Boolean classic, @Nullable ResourceLocation camera) {
		classicLayoutOverride = classic;
		cameraPreset = camera;
		CombatMouseMovementClient.setFlightMode(mouse);
		publishCameraPreset();
	}

	public static void tick() {
		CombatFlightGlideClient.tick();
		publishCameraPreset();
		CombatFlightCameraClient.tick();
		if (!isActiveInCombat(Minecraft.getInstance().player)) {
			omnidirectionalSprintActive = false;
		}
	}

	public static void reset() {
		classicLayoutOverride = null;
		cameraPreset = null;
		omnidirectionalSprintActive = false;
		CombatFlightGlideClient.reset();
		publishCameraPreset();
		CombatFlightCameraClient.reset();
	}

	private static void publishCameraPreset() {
		ResourceLocation next = cameraPreset();
		if (java.util.Objects.equals(next, effectiveCameraPreset)) return;
		ResourceLocation previous = effectiveCameraPreset;
		effectiveCameraPreset = next;
		MinecraftForge.EVENT_BUS.post(new CombatFlightCameraPresetEvent(previous, next));
	}

	public static Vec3 consumeMovement(LocalPlayer player) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen != null || !mc.isWindowActive()) {
			CombatMouseMovementClient.clearAccumulatedInput();
			CombatFlightCameraClient.recordFlightVelocity(Vec3.ZERO);
			return Vec3.ZERO;
		}
		boolean classic = isClassicLayout(mc, player.input);
		double tier = speedTier(mc, classic);
		int vertical = (player.input.jumping ? 1 : 0) - (player.input.shiftKeyDown ? 1 : 0);
		boolean use3DPitchFlight = !classic
				&& CombatMouseMovementClient.getFlightMode() == MouseMovementMode.OFF
				&& YHModConfig.CLIENT.combatFlightPitchMovementEnabled.get();
		Vec3 keyboard;
		if (use3DPitchFlight) {
			Vec3 forward3D;
			Vec3 rightHoriz;
			if (CombatFlightCameraClient.isBuiltInCameraActive()) {
				forward3D = CombatFlightCameraClient.getCameraForward3D();
				rightHoriz = CombatFlightCameraClient.getCameraRightHorizontal();
			} else {
				forward3D = CombatFlightCameraMath.forward3D(player.getYRot(), player.getXRot());
				rightHoriz = CombatFlightCameraMath.rightHorizontal(player.getYRot());
			}
			keyboard = CombatFlightMotion.keyboardInput3D(forward3D, rightHoriz,
					player.input.forwardImpulse, player.input.leftImpulse, vertical);
		} else {
			Vec3 forward = CombatMouseMovementClient.getCameraHorizontalForward(mc, player);
			boolean verticalArrows = classic && CombatMouseMovementClient.getFlightMode() == MouseMovementMode.VERTICAL;
			keyboard = CombatFlightMotion.keyboardInput(forward, player.input.forwardImpulse, player.input.leftImpulse,
					vertical, verticalArrows);
		}
		Vec3 mouse = Vec3.ZERO;
		if (CombatControlWheelOverlay.isOpen() || CombatControlWheelOverlay.isSelecting(player)) {
			CombatMouseMovementClient.clearAccumulatedInput();
		} else {
			mouse = CombatMouseMovementClient.consumeFlightInput(mc, player);
		}
		Vec3 combined = keyboard.add(mouse);
		boolean highSpeedMoving = tier >= 1.0 && combined.lengthSqr() > 1.0E-4;
		omnidirectionalSprintActive = highSpeedMoving;
		if (highSpeedMoving && !player.isSprinting()) {
			player.setSprinting(true);
		} else if (!highSpeedMoving && player.isSprinting() && !CombatFlightGlideClient.isBoosting()) {
			player.setSprinting(false);
		}
		Vec3 step = CombatFlightMotion.displacement(combined, player.getAbilities().getFlyingSpeed(),
				YHModConfig.COMMON.combatFlightSpeedMultiplier.get(), tier);
		step = CombatFlightGlideClient.computeMovementStep(mc, player, step);
		CombatFlightCameraClient.recordFlightVelocity(step);
		return step;
	}

	static boolean isLowSpeed(Minecraft mc, LocalPlayer player) {
		return speedTier(mc, isClassicLayout(mc, player.input)) < 1.0;
	}

	private static double speedTier(Minecraft mc, boolean classic) {
		boolean modifierHeld = classic ? ClassicControlClient.isFlightFocusKeyHeld(mc) : mc.options.keySprint.isDown();
		return CombatFlightMotion.speedTier(classic, modifierHeld);
	}

	@Nullable
	public static LivingEntity mouseFlightAimTarget(Minecraft mc) {
		if (!SpellTargetLockClient.isManuallyPinned()) return null;
		LocalPlayer player = mc.player;
		if (!usesManualFlight(player) || CombatMouseMovementClient.getFlightMode() == MouseMovementMode.OFF
				|| mc.screen != null || mc.isPaused() || !mc.isWindowActive() || !mc.mouseHandler.isMouseGrabbed()
				|| CombatControlWheelOverlay.isOpen() || CombatControlWheelOverlay.isSelecting(player)
				|| CombatMouseMovementClient.isSuppressed()) return null;
		return SpellTargetLockClient.confirmedPinnedTarget();
	}

	/** Drive the player aim used by vanilla and follow cameras during an explicit lock. */
	public static void updateMouseFlightAim() {
		Minecraft mc = Minecraft.getInstance();
		var target = mouseFlightAimTarget(mc);
		if (target == null) return;
		LocalPlayer player = mc.player;
		Vec3 direction = target.getEyePosition().subtract(player.getEyePosition());
		if (direction.lengthSqr() < 1.0E-8) return;
		float yaw = player.getYRot();
		if (direction.horizontalDistanceSqr() > 1.0E-8) {
			float targetYaw = (float) Math.toDegrees(Mth.atan2(direction.z, direction.x)) - 90.0f;
			yaw += Mth.wrapDegrees(targetYaw - yaw);
		}
		player.setYRot(yaw);
		// Follow cameras interpolate head yaw, while the local view uses player yaw.
		player.yHeadRotO = player.yRotO;
		player.setYHeadRot(yaw);
		player.setXRot((float) -Math.toDegrees(Mth.atan2(direction.y, direction.horizontalDistance())));
	}
}
