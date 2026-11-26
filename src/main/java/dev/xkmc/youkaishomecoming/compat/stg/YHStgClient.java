package dev.xkmc.youkaishomecoming.compat.stg;

import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicControlClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicSpellTargetToServer;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatMouseMovementClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.MouseMovementMode;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.client.SpellTargetHighlightClient;
import dev.xkmc.youkaishomecoming.content.client.SpellTargetLockClient;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.client.Minecraft;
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
}
