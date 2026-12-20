package dev.xkmc.youkaishomecoming.compat.stg.control;

import com.mojang.blaze3d.platform.InputConstants;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.client.CombatControlWheelOverlay;
import dev.xkmc.youkaishomecoming.content.client.DanmakuClientState;
import dev.xkmc.youkaishomecoming.content.client.SpellTargetLockClient;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.HashSet;
import java.util.Set;

/**
 * Built-in combat flight camera supporting DYNAMIC (DBZ rear lag), OVERHEAD (classic top-down),
 * and CHASE (classic rear follow) presets natively, plus decoupled entity facing.
 * Stays seamless across HOVER, BOOST, and ROLL and yields immediately to external camera mods via API.
 */
@OnlyIn(Dist.CLIENT)
public final class CombatFlightCameraClient {

	public static final ResourceLocation BUILTIN_DYNAMIC_PRESET = new ResourceLocation("youkaishomecoming", "dynamic");
	public static final ResourceLocation OVERHEAD_PRESET = new ResourceLocation("youkaishomecoming", "overhead");
	public static final ResourceLocation CHASE_PRESET = new ResourceLocation("youkaishomecoming", "chase");

	public enum BuiltInMode {
		NONE, DYNAMIC, OVERHEAD, CHASE
	}

	public record CameraPose(Vec3 position, float yaw, float pitch, boolean detached) {}

	private static final float MAX_CAM_PITCH = 88.0f;
	private static final float MAX_FREE_FLIGHT_PITCH = 30.0f;
	private static final float ENTER_BLEND_SECONDS = 0.18f;
	private static final float EXIT_BLEND_SECONDS = 0.16f;
	private static final int AIM_HOLD_TICKS = 12;
	private static final double AIM_RAY_DISTANCE = 128.0;
	private static final double MIN_CAMERA_DISTANCE = 1.25;
	private static final double CLIP_BACKOFF = 0.14;
	private static final double PAN_SPEED = 3.0;
	private static final double HEIGHT_STEP = 1.0;
	private static final long DOUBLE_CLICK_NANOS = 300_000_000L;

	private static final Set<String> EXTERNAL_YIELD_SOURCES = new HashSet<>();
	private static final CombatFlightCameraMath.DynamicOffsetState DYNAMIC_OFFSET = new CombatFlightCameraMath.DynamicOffsetState();
	private static final CombatFlightCameraMath.PresetProfile OVERHEAD_PROFILE = CombatFlightCameraMath.PresetProfile.createOverhead();
	private static final CombatFlightCameraMath.PresetProfile CHASE_PROFILE = CombatFlightCameraMath.PresetProfile.createChase();

	private static BuiltInMode mode = BuiltInMode.NONE;
	private static boolean cameraInitialized;
	private static float camYaw;
	private static float camPitch;
	private static float presetBaseYaw;
	private static float cameraBlend;
	private static long lastFrameNanos;
	private static int aimHoldTicks;
	private static Vec3 lastCameraPos = Vec3.ZERO;
	private static Vec3 lastFlightVelocity = Vec3.ZERO;
	private static CombatFlightRegime regime = CombatFlightRegime.INACTIVE;
	private static float lastSyncedYaw = Float.NaN;
	private static float lastSyncedPitch = Float.NaN;

	// Middle-mouse adjustment state for built-in OVERHEAD / CHASE profiles
	private static boolean mmbHeld;
	private static boolean mmbDragged;
	private static long lastMmbClickNanos = -1L;

	private CombatFlightCameraClient() {}

	public static void setExternalYield(String source, boolean yielded) {
		if (source == null || source.isBlank()) return;
		if (yielded) EXTERNAL_YIELD_SOURCES.add(source);
		else EXTERNAL_YIELD_SOURCES.remove(source);
	}

	public static boolean isExternallyYielded() {
		return !EXTERNAL_YIELD_SOURCES.isEmpty();
	}

	public static CombatFlightRegime getRegime() {
		return regime;
	}

	public static BuiltInMode getMode() {
		return mode;
	}

	/** True strictly when the built-in DYNAMIC rear camera owns the view (screen-center reticle). */
	public static boolean isBuiltInCameraActive() {
		return mode == BuiltInMode.DYNAMIC;
	}

	/** True when ANY built-in combat flight camera mode (DYNAMIC, OVERHEAD, or CHASE) owns the view. */
	public static boolean isAnyBuiltInCameraActive() {
		return mode != BuiltInMode.NONE;
	}

	/** True while a built-in camera is detached (including smooth exit blend). */
	public static boolean isDetachedCameraActive() {
		return (mode != BuiltInMode.NONE || cameraBlend > 0.05f) && cameraInitialized;
	}

	public static float getCameraYaw() {
		return camYaw;
	}

	public static float getCameraPitch() {
		return camPitch;
	}

	public static Vec3 getCameraForward3D() {
		return CombatFlightCameraMath.forward3D(camYaw, camPitch);
	}

	public static Vec3 getCameraRightHorizontal() {
		return CombatFlightCameraMath.rightHorizontal(camYaw);
	}

	public static void recordFlightVelocity(Vec3 step) {
		lastFlightVelocity = step == null ? Vec3.ZERO : step;
	}

	public static BuiltInMode resolveDesiredMode(@Nullable Minecraft mc) {
		if (mc == null || mc.player == null || mc.level == null) return BuiltInMode.NONE;
		if (!YHModConfig.CLIENT.combatFlightDynamicCameraEnabled.get()) return BuiltInMode.NONE;
		if (isExternallyYielded() || mc.getCameraEntity() != mc.player) return BuiltInMode.NONE;
		LocalPlayer player = mc.player;
		if (!CombatFlightClient.isActiveInCombat(player)) return BuiltInMode.NONE;

		ResourceLocation preset = CombatFlightClient.cameraPreset();
		if (OVERHEAD_PRESET.equals(preset)) return BuiltInMode.OVERHEAD;
		if (CHASE_PRESET.equals(preset)) return BuiltInMode.CHASE;
		if (CombatFlightClient.FIRST_PERSON_PRESET.equals(preset)) return BuiltInMode.NONE;

		if (CombatFlightClient.isClassicLayout() || CombatMouseMovementClient.getFlightMode() != MouseMovementMode.OFF) {
			return BuiltInMode.OVERHEAD;
		}
		return (preset == null || BUILTIN_DYNAMIC_PRESET.equals(preset)) ? BuiltInMode.DYNAMIC : BuiltInMode.NONE;
	}

	public static boolean wantsBuiltInCamera(@Nullable Minecraft mc) {
		return resolveDesiredMode(mc) == BuiltInMode.DYNAMIC;
	}

	@Nullable
	private static CombatFlightCameraMath.PresetProfile activeProfile() {
		return switch (mode) {
			case OVERHEAD -> OVERHEAD_PROFILE;
			case CHASE -> CHASE_PROFILE;
			default -> null;
		};
	}

	/** Called from CombatMouseHandlerMixin during MouseHandler#turnPlayer. */
	public static boolean handleMouseDelta(@Nullable LocalPlayer player, double yawDelta, double pitchDelta) {
		Minecraft mc = Minecraft.getInstance();
		if (mode == BuiltInMode.NONE || player == null || player != mc.player) return false;
		if (mc.screen != null || mc.isPaused() || !mc.isWindowActive() || !mc.mouseHandler.isMouseGrabbed()) {
			return false;
		}

		if (mode == BuiltInMode.DYNAMIC) {
			float dYaw = (float) (yawDelta * 0.15);
			float dPitch = (float) (pitchDelta * 0.15);
			camYaw += dYaw;
			camPitch = Mth.clamp(camPitch + dPitch, -MAX_CAM_PITCH, MAX_CAM_PITCH);
			if (!YHModConfig.CLIENT.combatFlightDecoupleFacing.get()) {
				applyPlayerRotation(player, camYaw, camPitch, false);
			}
			return true;
		}

		// OVERHEAD / CHASE: middle-mouse drag adjusts profile yawOffset/pitchOffset
		CombatFlightCameraMath.PresetProfile profile = activeProfile();
		if (profile != null && isMiddleHeld(mc)) {
			mmbDragged = true;
			profile.yawOffset = Mth.wrapDegrees(profile.yawOffset + (float) (yawDelta * 0.15));
			profile.pitchOffset = Mth.clamp(profile.pitchOffset + (float) (pitchDelta * 0.15),
					-profile.defaultPitch - 80.0f, 88.0f - profile.defaultPitch);
			return true;
		}
		return false;
	}

	/** Called from Forge InputEvent.MouseButton.Pre for middle-mouse reset gesture on OVERHEAD/CHASE. */
	public static boolean handleMouseButton(int button, int action) {
		if (button != GLFW.GLFW_MOUSE_BUTTON_MIDDLE) return false;
		CombatFlightCameraMath.PresetProfile profile = activeProfile();
		Minecraft mc = Minecraft.getInstance();
		if (profile == null || mc.screen != null || !mc.isWindowActive()) {
			mmbHeld = false;
			return false;
		}
		if (action == GLFW.GLFW_PRESS) {
			long now = Util.getNanos();
			if (lastMmbClickNanos > 0L && now - lastMmbClickNanos <= DOUBLE_CLICK_NANOS) {
				profile.reset();
				lastMmbClickNanos = -1L;
				mmbDragged = true;
			} else {
				mmbDragged = false;
			}
			mmbHeld = true;
			return true;
		} else if (action == GLFW.GLFW_RELEASE) {
			mmbHeld = false;
			if (!mmbDragged) {
				lastMmbClickNanos = Util.getNanos();
			}
			mmbDragged = false;
			return true;
		}
		return false;
	}

	/** Called from Forge InputEvent.MouseScrollingEvent for MMB + wheel height adjustment on OVERHEAD/CHASE. */
	public static boolean handleMouseScroll(double scrollDelta) {
		CombatFlightCameraMath.PresetProfile profile = activeProfile();
		Minecraft mc = Minecraft.getInstance();
		if (profile == null || scrollDelta == 0.0 || !isMiddleHeld(mc) || mc.screen != null) return false;
		mmbDragged = true;
		profile.height = Mth.clamp(profile.height - Math.signum(scrollDelta) * HEIGHT_STEP,
				CombatFlightCameraMath.PresetProfile.MIN_HEIGHT, CombatFlightCameraMath.PresetProfile.MAX_HEIGHT);
		return true;
	}

	/** Called from MovementInputUpdateEvent so MMB+WASD pans OVERHEAD/CHASE without moving the player. */
	public static void handlePanInput(Input input) {
		CombatFlightCameraMath.PresetProfile profile = activeProfile();
		Minecraft mc = Minecraft.getInstance();
		if (profile == null || !isMiddleHeld(mc) || mc.screen != null) return;
		long handle = mc.getWindow().getWindow();
		double fwd = (InputConstants.isKeyDown(handle, GLFW.GLFW_KEY_W) ? 1 : 0)
				- (InputConstants.isKeyDown(handle, GLFW.GLFW_KEY_S) ? 1 : 0);
		double right = (InputConstants.isKeyDown(handle, GLFW.GLFW_KEY_D) ? 1 : 0)
				- (InputConstants.isKeyDown(handle, GLFW.GLFW_KEY_A) ? 1 : 0);
		if (fwd == 0.0 && right == 0.0) return;
		mmbDragged = true;
		double len = Math.hypot(fwd, right);
		double step = PAN_SPEED / 20.0 / len;
		profile.offsetX = Mth.clamp(profile.offsetX + right * step,
				-CombatFlightCameraMath.PresetProfile.PAN_LIMIT, CombatFlightCameraMath.PresetProfile.PAN_LIMIT);
		profile.offsetZ = Mth.clamp(profile.offsetZ - fwd * step,
				-CombatFlightCameraMath.PresetProfile.PAN_LIMIT, CombatFlightCameraMath.PresetProfile.PAN_LIMIT);
		input.forwardImpulse = 0.0f;
		input.leftImpulse = 0.0f;
		input.up = input.down = input.left = input.right = false;
	}

	private static boolean isMiddleHeld(Minecraft mc) {
		if (mc == null || mc.getWindow() == null || !mc.isWindowActive()) return false;
		return mmbHeld || GLFW.glfwGetMouseButton(mc.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_MIDDLE) == GLFW.GLFW_PRESS;
	}

	public static void notifyCombatAim(@Nullable LocalPlayer player) {
		Minecraft mc = Minecraft.getInstance();
		if (mode != BuiltInMode.DYNAMIC || player == null || player != mc.player) return;
		aimHoldTicks = AIM_HOLD_TICKS;
		if (!YHModConfig.CLIENT.combatFlightDecoupleFacing.get()) return;
		alignPlayerToCameraAim(mc, player, true);
	}

	public static void tick() {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null) {
			reset();
			return;
		}

		BuiltInMode desired = resolveDesiredMode(mc);
		if (desired != mode) {
			if (desired == BuiltInMode.NONE) {
				exit(player, shouldCutImmediatelyOnExit(mc));
			} else {
				enter(player, desired);
			}
		}

		if (mode == BuiltInMode.NONE) {
			regime = CombatFlightRegime.INACTIVE;
			lastFlightVelocity = Vec3.ZERO;
			if (cameraBlend <= 0.001f) {
				cameraInitialized = false;
				DYNAMIC_OFFSET.reset();
			}
			return;
		}

		if (CombatFlightGlideClient.isRolling()) {
			regime = CombatFlightRegime.ROLL;
		} else if (CombatFlightGlideClient.isBoosting()) {
			regime = CombatFlightRegime.BOOST;
		} else {
			regime = CombatFlightRegime.HOVER;
		}

		if (mode != BuiltInMode.DYNAMIC) {
			presetBaseYaw = player.getYRot();
			camYaw = presetBaseYaw + (activeProfile() == null ? 0.0f : activeProfile().yawOffset);
			camPitch = activeProfile() == null ? 0.0f : activeProfile().effectivePitch();
			return;
		}

		// In BOOST / ROLL, follow the actual key-driven flight velocity unless aiming/casting.
		if (regime.isPoweredGlide()) {
			if (isCombatActionHeld(mc, player)) {
				aimHoldTicks = Math.max(aimHoldTicks, AIM_HOLD_TICKS);
			} else if (aimHoldTicks > 0) {
				aimHoldTicks--;
			}
			if (YHModConfig.CLIENT.combatFlightDecoupleFacing.get()) {
				updateDecoupledEntityFacing(mc, player);
			} else {
				applyPlayerRotation(player, camYaw, camPitch, false);
			}
			return;
		}

		boolean activeCombatOutput = isCombatActionHeld(mc, player);
		if (activeCombatOutput) {
			aimHoldTicks = Math.max(aimHoldTicks, AIM_HOLD_TICKS);
		} else if (aimHoldTicks > 0) {
			aimHoldTicks--;
		}

		if (YHModConfig.CLIENT.combatFlightDecoupleFacing.get()) {
			updateDecoupledEntityFacing(mc, player);
		} else {
			applyPlayerRotation(player, camYaw, camPitch, false);
		}
	}

	private static void enter(LocalPlayer player, BuiltInMode next) {
		BuiltInMode prev = mode;
		mode = next;
		if (!cameraInitialized || cameraBlend <= 0.001f || prev == BuiltInMode.NONE) {
			camYaw = player.getYRot();
			camPitch = Mth.clamp(player.getXRot(), -MAX_CAM_PITCH, MAX_CAM_PITCH);
			presetBaseYaw = player.getYRot();
			cameraInitialized = true;
			DYNAMIC_OFFSET.reset();
			lastCameraPos = player.getEyePosition(1.0f);
		}
		lastFrameNanos = Util.getNanos();
		aimHoldTicks = 0;
		mmbHeld = false;
		mmbDragged = false;
		lastSyncedYaw = player.getYRot();
		lastSyncedPitch = player.getXRot();
	}

	private static void exit(LocalPlayer player, boolean immediateCut) {
		BuiltInMode prev = mode;
		mode = BuiltInMode.NONE;
		regime = CombatFlightRegime.INACTIVE;
		aimHoldTicks = 0;
		mmbHeld = false;
		mmbDragged = false;
		lastFlightVelocity = Vec3.ZERO;
		if (prev == BuiltInMode.DYNAMIC && cameraInitialized && player.isAlive()) {
			player.setYRot(camYaw);
			player.yRotO = camYaw;
			player.setYHeadRot(camYaw);
			player.yHeadRotO = camYaw;
			player.setXRot(camPitch);
			player.xRotO = camPitch;
		}
		if (immediateCut) {
			cameraBlend = 0.0f;
			cameraInitialized = false;
			DYNAMIC_OFFSET.reset();
		}
	}

	private static boolean shouldCutImmediatelyOnExit(@Nullable Minecraft mc) {
		if (mc == null || mc.player == null || mc.level == null) return true;
		if (isExternallyYielded() || mc.getCameraEntity() != mc.player) return true;
		ResourceLocation preset = CombatFlightClient.cameraPreset();
		return preset != null && !CombatFlightClient.FIRST_PERSON_PRESET.equals(preset)
				&& !BUILTIN_DYNAMIC_PRESET.equals(preset)
				&& !OVERHEAD_PRESET.equals(preset)
				&& !CHASE_PRESET.equals(preset);
	}

	private static boolean isCombatActionHeld(Minecraft mc, LocalPlayer player) {
		if (mc.screen == null && !mc.isPaused() && mc.isWindowActive() && !CombatControlWheelOverlay.isOpen()) {
			if (mc.options.keyAttack.isDown() || mc.options.keyUse.isDown() || player.isUsingItem()) {
				return true;
			}
		}
		return DanmakuClientState.hasActiveSpellOutput(GrazeCapability.HOLDER.get(player));
	}

	private static void updateDecoupledEntityFacing(Minecraft mc, LocalPlayer player) {
		if (aimHoldTicks > 0) {
			alignPlayerToCameraAim(mc, player, false);
			return;
		}
		Vec3 vel = lastFlightVelocity;
		if (vel.lengthSqr() < 1.0E-8) {
			vel = new Vec3(player.getX() - player.xo, player.getY() - player.yo, player.getZ() - player.zo);
		}
		float maxStep = (float) (YHModConfig.CLIENT.combatFlightEntityTurnSpeed.get() / 20.0);
		double horizSqr = vel.x * vel.x + vel.z * vel.z;
		if (horizSqr > 1.0E-5) {
			float targetYaw = CombatFlightCameraMath.yawFromHorizontal(vel.x, vel.z);
			float nextYaw = CombatFlightCameraMath.stepAngleDeg(player.getYRot(), targetYaw, maxStep);
			float targetPitch = CombatFlightCameraMath.pitchFromVector(vel.x, vel.y, vel.z, MAX_FREE_FLIGHT_PITCH);
			float nextPitch = CombatFlightCameraMath.stepAngleDeg(player.getXRot(), targetPitch, maxStep * 0.55f);
			applyPlayerRotation(player, nextYaw, nextPitch, false);
		} else {
			float nextPitch = CombatFlightCameraMath.stepAngleDeg(player.getXRot(), 0.0f, 8.0f);
			player.setXRot(nextPitch);
		}
	}

	private static void alignPlayerToCameraAim(Minecraft mc, LocalPlayer player, boolean sendPacketNow) {
		Vec3 aimPoint = computeCrosshairAimPoint(mc, player, 1.0f);
		Vec3 eye = player.getEyePosition(1.0f);
		Vec3 dir = aimPoint.subtract(eye);
		float targetYaw = camYaw;
		float targetPitch = camPitch;
		if (dir.lengthSqr() > 1.0E-6) {
			if (dir.horizontalDistanceSqr() > 1.0E-6) {
				targetYaw = CombatFlightCameraMath.yawFromHorizontal(dir.x, dir.z);
			}
			targetPitch = CombatFlightCameraMath.pitchFromVector(dir.x, dir.y, dir.z, 89.5f);
		}
		float currentYaw = player.getYRot();
		float alignedYaw = currentYaw + CombatFlightCameraMath.shortestAngleDiff(currentYaw, targetYaw);
		applyPlayerRotation(player, alignedYaw, targetPitch, sendPacketNow);
	}

	private static void applyPlayerRotation(LocalPlayer player, float yaw, float pitch, boolean sendPacketNow) {
		player.setYRot(yaw);
		player.setYHeadRot(yaw);
		player.yBodyRot = player.yBodyRot + CombatFlightCameraMath.shortestAngleDiff(player.yBodyRot, yaw);
		player.setXRot(Mth.clamp(pitch, -89.5f, 89.5f));
		if (sendPacketNow && player.connection != null) {
			boolean changed = Float.isNaN(lastSyncedYaw)
					|| Math.abs(CombatFlightCameraMath.shortestAngleDiff(lastSyncedYaw, yaw)) > 0.25f
					|| Math.abs(lastSyncedPitch - player.getXRot()) > 0.25f;
			if (changed) {
				player.connection.send(new ServerboundMovePlayerPacket.Rot(yaw, player.getXRot(), player.onGround()));
				lastSyncedYaw = yaw;
				lastSyncedPitch = player.getXRot();
			}
		}
	}

	public static Vec3 computeCrosshairAimPoint(Minecraft mc, LocalPlayer player, float partialTick) {
		LivingEntity pinned = SpellTargetLockClient.confirmedPinnedTarget();
		if (pinned != null && DanmakuClientState.hasActiveSpellOutput(GrazeCapability.HOLDER.get(player))) {
			return pinned.getEyePosition(partialTick);
		}
		Vec3 camStart = lastCameraPos.lengthSqr() > 1.0E-6 ? lastCameraPos : player.getEyePosition(partialTick);
		Vec3 look = CombatFlightCameraMath.forward3D(camYaw, camPitch);
		Vec3 end = camStart.add(look.scale(AIM_RAY_DISTANCE));
		Vec3 blockHit = mc.level.clip(new ClipContext(camStart, end, ClipContext.Block.OUTLINE,
				ClipContext.Fluid.NONE, player)).getLocation();
		var entityHit = ProjectileUtil.getEntityHitResult(player, camStart, blockHit,
				new AABB(camStart, blockHit).inflate(1.0),
				entity -> entity != player && !entity.isSpectator() && entity.isPickable(),
				camStart.distanceToSqr(blockHit));
		return entityHit == null ? blockHit : entityHit.getLocation();
	}

	@Nullable
	public static CameraPose computeCameraPose(BlockGetter level, Entity entity, float partialTick) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || entity != mc.player) return null;
		if (mode == BuiltInMode.NONE && cameraBlend <= 0.001f) return null;
		if (!cameraInitialized) return null;

		long now = Util.getNanos();
		double dt = mc.isPaused() ? 0.0
				: (lastFrameNanos == 0L ? 0.016 : Mth.clamp((now - lastFrameNanos) / 1_000_000_000.0, 0.0005, 0.1));
		lastFrameNanos = now;

		if (mode != BuiltInMode.NONE) {
			cameraBlend = Math.min(1.0f, cameraBlend + (float) (dt / ENTER_BLEND_SECONDS));
		} else {
			cameraBlend = Math.max(0.0f, cameraBlend - (float) (dt / EXIT_BLEND_SECONDS));
			if (cameraBlend <= 0.001f) {
				cameraInitialized = false;
				DYNAMIC_OFFSET.reset();
				return null;
			}
		}

		float smoothBlend = cameraBlend * cameraBlend * (3.0f - 2.0f * cameraBlend);
		Vec3 eyePos = entity.getEyePosition(partialTick);

		if (mode == BuiltInMode.OVERHEAD || mode == BuiltInMode.CHASE) {
			CombatFlightCameraMath.PresetProfile profile = activeProfile();
			float baseYaw = entity.getViewYRot(partialTick);
			float yaw = baseYaw + profile.yawOffset;
			float pitch = profile.effectivePitch();
			Vec3 anchor = entity.getPosition(partialTick).add(0.0, entity.getBbHeight() * 0.55, 0.0);
			Vec3 rawPos = profile.desiredPosition(anchor, baseYaw);
			Vec3 safePos = clipPoint(level, entity, anchor, rawPos);
			Vec3 blended = eyePos.lerp(safePos, smoothBlend);
			camYaw = yaw;
			camPitch = pitch;
			lastCameraPos = blended;
			return new CameraPose(blended, yaw, pitch, smoothBlend > 0.05f);
		}

		float renderYaw = mode == BuiltInMode.DYNAMIC ? camYaw : Mth.rotLerp(smoothBlend, entity.getViewYRot(partialTick), camYaw);
		float renderPitch = mode == BuiltInMode.DYNAMIC ? camPitch : Mth.lerp(smoothBlend, entity.getViewXRot(partialTick), camPitch);

		CombatFlightCameraMath.DynamicCameraParams params = readParams();
		Vec3 vel = mode == BuiltInMode.DYNAMIC ? lastFlightVelocity : Vec3.ZERO;
		DYNAMIC_OFFSET.update(vel, renderYaw, renderPitch, dt, params, regimeDynamicScale());

		Vec3 forward = CombatFlightCameraMath.forward3D(renderYaw, renderPitch);
		Vec3 right = CombatFlightCameraMath.rightHorizontal(renderYaw);
		Vec3 up = CombatFlightCameraMath.cameraUp(renderYaw, renderPitch);

		double restUp = YHModConfig.CLIENT.combatFlightCameraVerticalOffset.get();
		Vec3 rawFocus = eyePos
				.add(up.scale((restUp + DYNAMIC_OFFSET.focusUp()) * smoothBlend))
				.add(right.scale(DYNAMIC_OFFSET.focusRight() * smoothBlend));
		Vec3 safeFocus = clipPoint(level, entity, eyePos, rawFocus);

		double boostExtra = regime == CombatFlightRegime.BOOST ? 0.65 : 0.0;
		double baseDistance = YHModConfig.CLIENT.combatFlightCameraDistance.get() + boostExtra;
		double effectiveDistance = Math.max(MIN_CAMERA_DISTANCE, baseDistance + DYNAMIC_OFFSET.extraDistance()) * smoothBlend;
		double safeDistance = clipZoom(level, entity, safeFocus, forward.scale(-1.0), effectiveDistance);
		Vec3 finalPos = safeFocus.add(forward.scale(-safeDistance));
		lastCameraPos = finalPos;

		return new CameraPose(finalPos, renderYaw, renderPitch, smoothBlend > 0.05f);
	}

	private static double regimeDynamicScale() {
		return switch (regime) {
			case BOOST -> 1.35;
			case ROLL -> 1.15;
			default -> 1.0;
		};
	}

	private static CombatFlightCameraMath.DynamicCameraParams readParams() {
		return new CombatFlightCameraMath.DynamicCameraParams(
				YHModConfig.CLIENT.combatFlightCameraLateralStrength.get(),
				YHModConfig.CLIENT.combatFlightCameraLateralMax.get(),
				YHModConfig.CLIENT.combatFlightCameraVerticalStrength.get(),
				YHModConfig.CLIENT.combatFlightCameraVerticalMax.get(),
				YHModConfig.CLIENT.combatFlightCameraDepthStrength.get(),
				YHModConfig.CLIENT.combatFlightCameraDepthMax.get(),
				8.5, 5.5
		);
	}

	private static Vec3 clipPoint(BlockGetter level, Entity entity, Vec3 from, Vec3 to) {
		Vec3 delta = to.subtract(from);
		double len = delta.length();
		if (len < 1.0E-5) return to;
		HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity));
		if (hit.getType() == HitResult.Type.MISS) return to;
		double hitDist = Math.max(0.0, hit.getLocation().distanceTo(from) - CLIP_BACKOFF);
		return from.add(delta.scale(hitDist / len));
	}

	private static double clipZoom(BlockGetter level, Entity entity, Vec3 focus, Vec3 backwardDir, double maxDistance) {
		if (maxDistance <= 1.0E-4) return 0.0;
		double best = maxDistance;
		for (int i = 0; i < 8; i++) {
			double ox = ((i & 1) * 2 - 1) * 0.1;
			double oy = (((i >> 1) & 1) * 2 - 1) * 0.1;
			double oz = (((i >> 2) & 1) * 2 - 1) * 0.1;
			Vec3 start = focus.add(ox, oy, oz);
			Vec3 end = start.add(backwardDir.scale(best));
			HitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity));
			if (hit.getType() != HitResult.Type.MISS) {
				double dist = hit.getLocation().distanceTo(start);
				if (dist < best) best = dist;
			}
		}
		return Math.max(0.0, best);
	}

	public static void reset() {
		EXTERNAL_YIELD_SOURCES.clear();
		DYNAMIC_OFFSET.reset();
		mode = BuiltInMode.NONE;
		cameraInitialized = false;
		camYaw = 0.0f;
		camPitch = 0.0f;
		presetBaseYaw = 0.0f;
		cameraBlend = 0.0f;
		lastFrameNanos = 0L;
		aimHoldTicks = 0;
		lastCameraPos = Vec3.ZERO;
		lastFlightVelocity = Vec3.ZERO;
		regime = CombatFlightRegime.INACTIVE;
		lastSyncedYaw = Float.NaN;
		lastSyncedPitch = Float.NaN;
		mmbHeld = false;
		mmbDragged = false;
		lastMmbClickNanos = -1L;
	}
}
