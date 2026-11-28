package dev.xkmc.youkaishomecoming.content.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.xkmc.youkaishomecoming.compat.stg.control.ClassicControlClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.PlayerTargetLockToServer;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.capability.PvpDuelService;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Combat-only native YH soft-lock state machine.
 * - Never forces camera rotation (decoupled from camera mods such as CMDCam).
 * - Modern combat: pre-lock on aim, capture on cast, and reacquire during active output.
 * - Classic combat: automatic soft lock within the same screen-space lock box.
 * - Non-combat: completely idle so existing non-combat highlight remains unchanged.
 */
@OnlyIn(Dist.CLIENT)
public final class SpellTargetLockClient {

	private static final double RANGE = GrazeHelper.SPELL_TARGET_RANGE;
	private static final String KEY_CATEGORY = "key.categories.youkaishomecoming";

	// Deliberately avoid Middle Mouse so CMDCam's camera pan/drag/reset gestures never collide.
	private static final KeyMapping TOGGLE_LOCK = new KeyMapping(
			"key.youkaishomecoming.target_lock",
			KeyConflictContext.IN_GAME,
			InputConstants.Type.KEYSYM,
			GLFW.GLFW_KEY_COMMA,
			KEY_CATEGORY
	);
	private static final KeyMapping CYCLE_TARGET = new KeyMapping(
			"key.youkaishomecoming.target_cycle",
			KeyConflictContext.IN_GAME,
			InputConstants.Type.KEYSYM,
			GLFW.GLFW_KEY_PERIOD,
			KEY_CATEGORY
	);

	private static final List<LivingEntity> candidates = new ArrayList<>();
	@Nullable private static Player lastPlayer;
	@Nullable private static ClientLevel lastLevel;
	@Nullable private static LivingEntity lockedTarget;
	@Nullable private static LivingEntity preLockTarget;
	private static boolean manuallyPinned;
	private static boolean autoLockPaused;
	private static boolean requestPending;
	private static boolean lockedInBox;
	private static boolean lastSpellActive;
	private static int scanDelay;
	private static long lockAcquireNanos;
	private static long castPulseNanos;
	private static boolean standaloneMarkerPolicyInstalled;
	private static boolean standaloneLockInputSuppressed;
	private static boolean combatTargetMarkersEnabled = true;
	@Nullable private static KeyMapping standaloneLockKey;
	@Nullable private static KeyMapping standaloneCycleKey;
	@Nullable private static InputConstants.Key standaloneLockBinding;
	@Nullable private static InputConstants.Key standaloneCycleBinding;
	@Nullable private static Method standaloneForceUnlock;

	private SpellTargetLockClient() {
	}

	public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
		event.register(TOGGLE_LOCK);
		event.register(CYCLE_TARGET);
	}

	public static boolean isCombatActive(@Nullable Player player, Minecraft mc) {
		return player != null && mc.level != null && player.isAlive() && !player.isSpectator()
				&& GrazeHelper.canReceiveDanmaku(player) && GrazeCapability.HOLDER.get(player).isInDanmakuCombat();
	}

	public static void tick() {
		Minecraft mc = Minecraft.getInstance();
		manageStandaloneLockOn(mc);
		Player player = mc.player;
		if (player != lastPlayer || mc.level != lastLevel) {
			clearLocalState();
			lastPlayer = player;
			lastLevel = mc.level;
		}
		if (!isCombatActive(player, mc)) {
			if (lockedTarget != null || requestPending) {
				requestTarget(null, false);
			}
			clearLocalState();
			drainKeyClicks();
			return;
		}

		// Detect spell activation edges for ceremonial cast confirmation pulse.
		var cap = GrazeCapability.HOLDER.get(player);
		boolean spellActive = DanmakuClientState.hasActiveSpellOutput(cap);
		if (spellActive && !lastSpellActive) {
			castPulseNanos = Util.getNanos();
		}
		lastSpellActive = spellActive;

		if (scanDelay-- <= 0) {
			refreshCandidates(player);
			scanDelay = 3;
		}

		if (preLockTarget != null && !isCandidate(player, preLockTarget)) {
			preLockTarget = null;
		}

		if (mc.screen != null || !mc.isWindowActive() || mc.isPaused()) {
			if (!requestPending && lockedTarget != null && !isCandidate(player, lockedTarget)) {
				requestTarget(null, false);
			}
			drainKeyClicks();
			return;
		}

		while (TOGGLE_LOCK.consumeClick()) {
			handleToggleLock(player);
		}
		while (CYCLE_TARGET.consumeClick()) {
			LivingEntity next = nextTarget(player);
			if (next != null) {
				requestTarget(next, true);
			}
		}
		if (!requestPending) {
			LivingEntity next = selectOngoingTarget(player, cap);
			if (next != lockedTarget) requestTarget(next, false);
		}
	}

	@Nullable
	private static LivingEntity selectOngoingTarget(Player player, GrazeCapability cap) {
		if ((manuallyPinned || lockedInBox) && isCandidate(player, lockedTarget)) return lockedTarget;
		return !autoLockPaused && (ClassicControlClient.isEnabled() || DanmakuClientState.hasActiveSpellOutput(cap))
				? capturableTarget(player) : null;
	}

	private static void handleToggleLock(Player player) {
		if (manuallyPinned) {
			autoLockPaused = true;
			requestTarget(null, false);
			return;
		}
		LivingEntity picked = capturableTarget(player);
		if (picked != null) {
			requestTarget(picked, true);
		}
	}

	/**
	 * Called right before casting a spell card, firing a non-spell, or right-clicking a spell card.
	 * Promotes the lock-box candidate before the server receives the cast request.
	 */
	public static void commitCastLock() {
		Minecraft mc = Minecraft.getInstance();
		Player player = mc.player;
		if (!isCombatActive(player, mc) || !DanmakuClientState.canUseSpellAttacks(player)
				|| CombatControlWheelOverlay.isOpen()) return;

		if (manuallyPinned) {
			castPulseNanos = Util.getNanos();
			return;
		}

		LivingEntity desired = capturableTarget(player);
		autoLockPaused = false;
		if (desired != lockedTarget || requestPending) {
			requestTarget(desired, false);
		}
		if (desired != null) {
			castPulseNanos = Util.getNanos();
		}
	}

	/** Updated every frame by SpellTargetMarkerRenderer from screen-space missile lock box projection. */
	static void updateLockBoxSelection(@Nullable LivingEntity bestInBox, boolean confirmedTargetInBox) {
		lockedInBox = confirmedTargetInBox;
		preLockTarget = bestInBox;
	}

	@Nullable
	private static LivingEntity capturableTarget(Player player) {
		LivingEntity target = preLockTarget;
		return isCandidate(player, target) && player.hasLineOfSight(target) ? target : null;
	}

	@Nullable
	public static LivingEntity preLockTarget() {
		return preLockTarget;
	}

	@Nullable
	public static LivingEntity lockedTarget() {
		return lockedTarget;
	}

	public static List<LivingEntity> candidates() {
		return List.copyOf(candidates);
	}

	public static long lockAcquireNanos() {
		return lockAcquireNanos;
	}

	public static long castPulseNanos() {
		return castPulseNanos;
	}

	public static boolean isManuallyPinned() {
		return manuallyPinned;
	}

	@Nullable
	public static LivingEntity confirmedPinnedTarget() {
		return manuallyPinned && !requestPending && isCandidate(Minecraft.getInstance().player, lockedTarget)
				? lockedTarget : null;
	}

	/** Runtime API gate for combat target diamonds. Readiness is checked separately at display time. */
	public static boolean areCombatTargetMarkersEnabled() {
		return combatTargetMarkersEnabled;
	}

	public static void setCombatTargetMarkersEnabled(boolean enabled) {
		combatTargetMarkersEnabled = enabled;
	}

	public static boolean isEligibleTarget(Player player, @Nullable LivingEntity target) {
		if (player == null || !SpellTargetHighlightClient.isEligibleTarget(player, target)) return false;
		if (target instanceof Player opponent && !PvpDuelService.canFight(player, opponent)) return false;
		return GrazeHelper.isValidPlayerSpellTarget(player, target);
	}

	private static boolean isCandidate(Player player, @Nullable LivingEntity target) {
		return isEligibleTarget(player, target);
	}

	private static void refreshCandidates(Player player) {
		candidates.clear();
		AABB area = player.getBoundingBox().inflate(RANGE);
		var cap = GrazeCapability.HOLDER.get(player);
		for (LivingEntity entity : player.level().getEntitiesOfClass(LivingEntity.class, area,
				target -> isCandidate(player, target))) {
			candidates.add(entity);
		}
		candidates.sort(Comparator
				.comparingInt((LivingEntity target) -> cap.isInSession(target.getUUID()) ? 0 : 1)
				.thenComparingDouble(target -> viewAngle(player, target))
				.thenComparingDouble(player::distanceToSqr));
	}

	@Nullable
	private static LivingEntity nextTarget(Player player) {
		if (candidates.isEmpty()) return null;
		int index = candidates.indexOf(lockedTarget);
		for (int i = 1; i <= candidates.size(); i++) {
			LivingEntity target = candidates.get((index + i + candidates.size()) % candidates.size());
			if (isCandidate(player, target) && player.hasLineOfSight(target)) return target;
		}
		return null;
	}

	private static double viewAngle(Player player, LivingEntity target) {
		var direction = target.getEyePosition().subtract(player.getEyePosition()).normalize();
		return Math.acos(Math.max(-1.0, Math.min(1.0, player.getViewVector(1).dot(direction))));
	}

	public static void requestTarget(@Nullable LivingEntity target, boolean pin) {
		requestPending = target != null;
		manuallyPinned = target != null && pin;
		if (target != null) autoLockPaused = false;
		if (target == null) lockedTarget = null;
		if (Minecraft.getInstance().getConnection() != null) {
			YoukaisHomecoming.HANDLER.toServer(new PlayerTargetLockToServer(target == null ? -1 : target.getId()));
		}
	}

	public static void applyServerTarget(int entityId) {
		Minecraft mc = Minecraft.getInstance();
		var level = mc.level;
		requestPending = false;
		LivingEntity next = entityId < 0 || level == null || !isCombatActive(mc.player, mc) ? null
				: level.getEntity(entityId) instanceof LivingEntity living && isCandidate(mc.player, living)
				? living : null;
		if (next != null && next != lockedTarget) {
			lockAcquireNanos = Util.getNanos();
		}
		// The next projection checks the confirmed target against the box itself.
		if (next != lockedTarget) lockedInBox = next != null;
		lockedTarget = next;
		if (next == null) {
			manuallyPinned = false;
		}
	}

	public static void reset() {
		restoreStandaloneLockInputs();
		standaloneMarkerPolicyInstalled = false;
		combatTargetMarkersEnabled = true;
		clearLocalState();
		lastPlayer = null;
		lastLevel = null;
		drainKeyClicks();
	}

	private static void clearLocalState() {
		lockedTarget = null;
		preLockTarget = null;
		manuallyPinned = false;
		autoLockPaused = false;
		requestPending = false;
		lockAcquireNanos = 0;
		castPulseNanos = 0;
		lockedInBox = false;
		lastSpellActive = false;
		candidates.clear();
		scanDelay = 0;
	}

	private static void drainKeyClicks() {
		while (TOGGLE_LOCK.consumeClick()) {}
		while (CYCLE_TARGET.consumeClick()) {}
	}

	@SuppressWarnings("unchecked")
	private static void manageStandaloneLockOn(Minecraft mc) {
		if (!ModList.get().isLoaded("lockon")) return;
		boolean combat = isCombatActive(mc.player, mc);
		try {
			Class<?> markers = Class.forName("tfar.lockon.TargetMarkers");
			if (!standaloneMarkerPolicyInstalled) {
				markers.getMethod("setExternalVisibility", java.util.function.Predicate.class)
						.invoke(null, (java.util.function.Predicate<Player>) player ->
								!isCombatActive(player, Minecraft.getInstance()));
				standaloneMarkerPolicyInstalled = true;
			}
			Class<?> handler = Class.forName("tfar.lockon.LockOnHandler");
			if (standaloneForceUnlock == null) standaloneForceUnlock = handler.getMethod("forceUnlock");
			if (combat) {
				if (!standaloneLockInputSuppressed) {
					standaloneLockKey = (KeyMapping) handler.getField("LOCK_ON").get(null);
					standaloneCycleKey = (KeyMapping) handler.getField("TAB").get(null);
					standaloneLockBinding = standaloneLockKey == null ? null : standaloneLockKey.getKey();
					standaloneCycleBinding = standaloneCycleKey == null ? null : standaloneCycleKey.getKey();
					standaloneLockInputSuppressed = true;
					if (standaloneLockKey != null) {
						standaloneLockKey.setKey(InputConstants.UNKNOWN);
						standaloneLockKey.setDown(false);
						while (standaloneLockKey.consumeClick()) {}
					}
					if (standaloneCycleKey != null) {
						standaloneCycleKey.setKey(InputConstants.UNKNOWN);
						standaloneCycleKey.setDown(false);
						while (standaloneCycleKey.consumeClick()) {}
					}
				}
				standaloneForceUnlock.invoke(null);
			} else if (standaloneLockInputSuppressed) {
				restoreStandaloneLockInputs();
			}
		} catch (ReflectiveOperationException | LinkageError ignored) {
			restoreStandaloneLockInputs();
			// LockOn is optional. YH's native lock and reticle remain authoritative.
		}
	}

	private static void restoreStandaloneBinding(@Nullable KeyMapping mapping,
			@Nullable InputConstants.Key binding) {
		if (mapping != null && binding != null && mapping.getKey().equals(InputConstants.UNKNOWN)) {
			mapping.setKey(binding);
		}
	}

	private static void restoreStandaloneLockInputs() {
		if (!standaloneLockInputSuppressed) return;
		restoreStandaloneBinding(standaloneLockKey, standaloneLockBinding);
		restoreStandaloneBinding(standaloneCycleKey, standaloneCycleBinding);
		standaloneLockKey = standaloneCycleKey = null;
		standaloneLockBinding = standaloneCycleBinding = null;
		standaloneLockInputSuppressed = false;
	}

}
