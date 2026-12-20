package dev.xkmc.youkaishomecoming.compat.stg;

import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicControlClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicSpellTargetToServer;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightCameraClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatMouseMovementClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.client.CombatControlWheelOverlay;
import dev.xkmc.youkaishomecoming.content.client.DiamondWheel;
import dev.xkmc.youkaishomecoming.content.client.SpellTargetHighlightClient;
import dev.xkmc.youkaishomecoming.content.client.SpellTargetLockClient;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** Client state projection and server-validated requests for scripts and integrations. */
@OnlyIn(Dist.CLIENT)
public final class YHStgClient {

	private YHStgClient() {
	}

	public static boolean isClassicControlEnabled() {
		return ClassicControlClient.isEnabled();
	}

	public static String getControlMode() {
		return isClassicControlEnabled() ? "classic" : "modern";
	}

	/** Combined client config and session-local script gate; not a cast or target permission. */
	public static boolean isTargetHighlightEnabled() {
		return SpellTargetHighlightClient.isEnabled();
	}

	/** Allows client integrations to suppress YH spell target highlighting until disconnect. */
	public static void setTargetHighlightEnabled(boolean enabled) {
		SpellTargetHighlightClient.setEnabled(enabled);
	}

	/** Requests an explicit spell aim target; null releases it. True means queued, not accepted. */
	public static boolean setSpellAimTarget(@Nullable LivingEntity target) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.level == null || minecraft.getConnection() == null) return false;
		if (target != null && (!isClassicControlEnabled() || !target.isAlive()
				|| target.level() != minecraft.level || target == minecraft.player
				|| !GrazeHelper.canAimSpellAt(minecraft.player, target))) return false;
		YoukaisHomecoming.HANDLER.toServer(new ClassicSpellTargetToServer(target == null ? -1 : target.getId()));
		return true;
	}

	/** Requests a server-validated YH combat lock target; independent of classic planar mode. */
	public static boolean setPlayerLockTarget(@Nullable LivingEntity target) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || minecraft.level == null || minecraft.getConnection() == null) return false;
		if (target != null && (!SpellTargetLockClient.isCombatActive(minecraft.player, minecraft)
				|| !target.isAlive() || target.level() != minecraft.level
				|| !GrazeHelper.canAimSpellAt(minecraft.player, target))) return false;
		SpellTargetLockClient.requestTarget(target, target != null);
		return true;
	}

	@Nullable
	public static LivingEntity getPlayerLockTarget() {
		return SpellTargetLockClient.lockedTarget();
	}

	@Nullable
	public static LivingEntity getCombatPreLockTarget() {
		return SpellTargetLockClient.preLockTarget();
	}

	/** Runtime combat target-diamond gate. Diamonds also require a currently usable spell attack. */
	public static boolean areCombatTargetMarkersEnabled() {
		return SpellTargetLockClient.areCombatTargetMarkersEnabled();
	}

	/** Enables or hides combat target diamonds until the next player/level reset. */
	public static void setCombatTargetMarkersEnabled(boolean enabled) {
		SpellTargetLockClient.setCombatTargetMarkersEnabled(enabled);
	}

	/** Requested combat mouse movement mode: "off", "horizontal", or "vertical". */
	public static String getMouseMovementMode() {
		return CombatMouseMovementClient.getRequestedMode().serializedName();
	}

	/** Actual active mouse movement plane right now (accounts for combat state and flight/floating). */
	public static String getEffectiveMouseMovementMode() {
		return CombatMouseMovementClient.getEffectiveMode().serializedName();
	}

	/** Sets combat mouse movement mode ("off", "horizontal", or "vertical"). */
	public static boolean setMouseMovementMode(String mode) {
		MouseMovementMode parsed = MouseMovementMode.fromName(mode);
		if (parsed == null) return false;
		return CombatMouseMovementClient.setMode(parsed, false);
	}

	/** Temporarily pauses YH mouse movement while an external integration (e.g. CMDCam) owns mouse drag. */
	public static void setMouseMovementSuppressed(String source, boolean suppressed) {
		CombatMouseMovementClient.setSuppressed(source, suppressed);
	}

	public static boolean isMouseMovementSuppressed() {
		return CombatMouseMovementClient.isSuppressed();
	}

	public static String getCombatFlightKeyboardLayout() {
		return CombatFlightClient.isClassicLayout() ? "classic" : "wasd";
	}

	public static boolean setCombatFlightKeyboardLayout(String layout) {
		if (!isFlightLayout(layout)) return false;
		CombatFlightClient.setClassicLayout("auto".equals(layout) ? null : "classic".equals(layout));
		return true;
	}

	public static String getCombatFlightMouseMode() {
		return CombatMouseMovementClient.getFlightMode().serializedName();
	}

	public static boolean setCombatFlightMouseMode(String mode) {
		MouseMovementMode parsed = MouseMovementMode.fromName(mode);
		if (parsed == null) return false;
		CombatMouseMovementClient.setFlightMode(parsed);
		return true;
	}

	@Nullable
	public static String getCombatFlightCameraPreset() {
		ResourceLocation preset = CombatFlightClient.cameraPreset();
		return preset == null ? null : preset.toString();
	}

	public static boolean setCombatFlightCameraPreset(@Nullable String camera) {
		ResourceLocation preset = camera == null ? null : ResourceLocation.tryParse(camera);
		if (camera != null && (camera.isBlank() || preset == null)) return false;
		CombatFlightClient.setCameraPreset(preset);
		return true;
	}

	public static boolean applyCombatFlightPreset(String mouse, String layout, @Nullable String camera) {
		MouseMovementMode mode = MouseMovementMode.fromName(mouse);
		ResourceLocation preset = camera == null ? null : ResourceLocation.tryParse(camera);
		if (mode == null || !isFlightLayout(layout)
				|| camera != null && (camera.isBlank() || preset == null)) return false;
		CombatFlightClient.applyPreset(mode, "auto".equals(layout) ? null : "classic".equals(layout), preset);
		return true;
	}

	private static boolean isFlightLayout(String layout) {
		return "auto".equals(layout) || "classic".equals(layout) || "wasd".equals(layout);
	}

	@Nullable
	public static String getCombatFlightWheelSlot() {
		var slot = CombatControlWheelOverlay.activeSlot();
		return slot == null ? null : slot.id();
	}

	public static boolean selectCombatFlightWheelSlot(String slot) {
		return CombatControlWheelOverlay.select(DiamondWheel.Slot.parse(slot));
	}

	public static String getDiamondWheelSlot(double offsetX, double offsetY, double centerRadius) {
		return DiamondWheel.slotAt(offsetX, offsetY, centerRadius).id();
	}

	public static void drawDiamondWheel(GuiGraphics graphics, float x, float y, float radius, @Nullable String highlightedSlot) {
		DiamondWheel.draw(graphics, x, y, radius, DiamondWheel.Slot.parse(highlightedSlot));
	}

	/** True while YH's built-in dynamic third-person combat flight camera owns the view. */
	public static boolean isBuiltInCombatFlightCameraActive() {
		return CombatFlightCameraClient.isBuiltInCameraActive();
	}

	/** Current combat flight regime: "inactive", "hover", "boost", or "roll". */
	public static String getCombatFlightRegime() {
		return CombatFlightCameraClient.getRegime().id();
	}

	/** Allows external camera mods/scripts to make YH's built-in combat flight camera yield cleanly. */
	public static void setCombatFlightCameraYield(String source, boolean yielded) {
		CombatFlightCameraClient.setExternalYield(source, yielded);
	}

	public static boolean isCombatFlightCameraYielded() {
		return CombatFlightCameraClient.isExternallyYielded();
	}

	public static float getCombatFlightCameraYaw() {
		return CombatFlightCameraClient.getCameraYaw();
	}

	public static float getCombatFlightCameraPitch() {
		return CombatFlightCameraClient.getCameraPitch();
	}

	public static String getCombatFlightCameraMode() {
		return CombatFlightCameraClient.getMode().name().toLowerCase(java.util.Locale.ROOT);
	}

	public static boolean isAnyBuiltInCombatFlightCameraActive() {
		return CombatFlightCameraClient.isAnyBuiltInCameraActive();
	}

	public static boolean isCombatFlightBoosting() {
		return dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightGlideClient.isBoosting();
	}

	public static boolean isCombatFlightRolling() {
		return dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightGlideClient.isRolling();
	}

	public static float getCombatFlightRollDegrees() {
		return dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightGlideClient.getRollAngleDegrees();
	}

	public static boolean requestCombatFlightBoostStart() {
		var player = Minecraft.getInstance().player;
		return player != null && dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightGlideClient.requestBoostStart(player);
	}

	public static void requestCombatFlightBoostStop() {
		var player = Minecraft.getInstance().player;
		if (player != null) dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightGlideClient.requestBoostStop(player);
	}

	public static boolean requestCombatFlightRoll(int strafe, int forward, boolean returnToBoost) {
		var player = Minecraft.getInstance().player;
		return player != null && dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightGlideClient.requestRoll(player, strafe, forward, returnToBoost);
	}
}
