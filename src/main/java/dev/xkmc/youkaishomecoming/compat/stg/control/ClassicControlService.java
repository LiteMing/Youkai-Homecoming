package dev.xkmc.youkaishomecoming.compat.stg.control;

import dev.xkmc.youkaishomecoming.compat.stg.YHStgApi;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.capability.PvpDuelService;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.content.entity.flight.PlayerRouteMotion;
import dev.xkmc.youkaishomecoming.content.spell.analysis.SpellPermissionService;
import dev.xkmc.youkaishomecoming.content.spell.item.SpellContainer;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.data.YHLangData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Server-owned, memory-only spell focus and classic planar controls. */
public final class ClassicControlService {

	private static final Set<UUID> ENABLED = new HashSet<>();
	private static final Map<UUID, FocusInput> FOCUS_INPUT = new HashMap<>();
	private record FocusInput(ServerPlayer player, long expiresAt) {}

	public static boolean isLowSpeed(@Nullable Player player) {
		if (!(player instanceof ServerPlayer server)) return false;
		FocusInput focus = FOCUS_INPUT.get(server.getUUID());
		if (focus == null || focus.player() != server) return false;
		if (server.level().getGameTime() >= focus.expiresAt() || !canUseFocus(server, isEnabled(server))) {
			FOCUS_INPUT.remove(server.getUUID());
			return false;
		}
		return true;
	}

	static boolean canUseFocus(Player player, boolean classic) {
		return GrazeCapability.HOLDER.get(player).isInDanmakuCombat()
				&& PlayerRouteMotion.eligible(player) && !PlayerRouteMotion.controls(player)
				&& !PlayerRouteMotion.spellOwnsMovement(player)
				&& (classic || player.getAbilities().flying && !player.onGround());
	}

	private static final Map<UUID, UUID> SPELL_AIM_TARGETS = new HashMap<>();
	private static final Map<UUID, UUID> PLAYER_LOCK_TARGETS = new HashMap<>();
	// Retain the last eligible held-card aim only while spell/non-spell output is running.
	private static final Map<UUID, UUID> CARD_AIM_TARGETS = new HashMap<>();

	private ClassicControlService() {
	}

	public static boolean isEnabled(ServerPlayer player) {
		return ENABLED.contains(player.getUUID());
	}

	/** Explicit client lock, validated against the existing server spell-target rules. */
	public static boolean setSpellAimTarget(ServerPlayer player, @Nullable LivingEntity target) {
		SPELL_AIM_TARGETS.remove(player.getUUID());
		if (target == null) return true;
		if (!canAimAt(player, target)) return false;
		SPELL_AIM_TARGETS.put(player.getUUID(), target.getUUID());
		return true;
	}

	/** Server-validated combat target lock used by YH's native lock-on controls (both modern and classic). */
	public static boolean setPlayerLockTarget(ServerPlayer player, @Nullable LivingEntity target) {
		UUID previous = PLAYER_LOCK_TARGETS.remove(player.getUUID());
		if (target == null) {
			if (previous != null) syncPlayerLock(player, null);
			return true;
		}
		if (!canUseNativeLock(player) || !isEligibleTarget(player, target)) {
			if (previous != null) PLAYER_LOCK_TARGETS.put(player.getUUID(), previous);
			syncPlayerLock(player, getPlayerLockTarget(player));
			return false;
		}
		PLAYER_LOCK_TARGETS.put(player.getUUID(), target.getUUID());
		syncPlayerLock(player, target);
		return true;
	}

	@Nullable
	public static LivingEntity getPlayerLockTarget(ServerPlayer player) {
		UUID id = PLAYER_LOCK_TARGETS.get(player.getUUID());
		if (id == null) return null;
		if (canUseNativeLock(player)
				&& player.serverLevel().getEntity(id) instanceof LivingEntity target
				&& isEligibleTarget(player, target)) return target;
		PLAYER_LOCK_TARGETS.remove(player.getUUID());
		syncPlayerLock(player, null);
		return null;
	}

	private static void syncPlayerLock(ServerPlayer player, @Nullable LivingEntity target) {
		YoukaisHomecoming.HANDLER.toClientPlayer(new PlayerTargetLockToClient(target == null ? -1 : target.getId()), player);
	}

	@Nullable
	public static LivingEntity getSpellAimTarget(@Nullable Player player) {
		if (!(player instanceof ServerPlayer sp)) return null;
		LivingEntity nativeTarget = getPlayerLockTarget(sp);
		if (nativeTarget != null) return nativeTarget;
		LivingEntity explicitTarget = null;
		UUID id = SPELL_AIM_TARGETS.get(sp.getUUID());
		if (id != null) {
			if (sp.serverLevel().getEntity(id) instanceof LivingEntity target && canAimAt(sp, target)) {
				explicitTarget = target;
			} else {
				SPELL_AIM_TARGETS.remove(sp.getUUID());
			}
		}
		UUID cardTarget = CARD_AIM_TARGETS.get(sp.getUUID());
		if (cardTarget != null) {
			if (SpellContainer.hasActiveSpell(sp)
					&& sp.serverLevel().getEntity(cardTarget) instanceof LivingEntity target
					&& isEligibleTarget(sp, target)) return explicitTarget != null ? explicitTarget : target;
			CARD_AIM_TARGETS.remove(sp.getUUID());
		}
		return explicitTarget;
	}

	private static boolean canUseNativeLock(ServerPlayer player) {
		return YHStgApi.isInDanmakuSession(player) && SpellPermissionService.canCast(player) && GrazeHelper.canReceiveDanmaku(player);
	}

	private static boolean canAimAt(ServerPlayer player, LivingEntity target) {
		return isEnabled(player) && YHStgApi.isInDanmakuSession(player)
				&& GrazeHelper.canReceiveDanmaku(player) && isEligibleTarget(player, target);
	}

	public static boolean isEligibleTarget(ServerPlayer player, LivingEntity target) {
		return isReachableTarget(player, target) && GrazeHelper.isValidPlayerSpellTarget(player, target);
	}

	private static boolean isReachableTarget(ServerPlayer player, LivingEntity target) {
		return player.isAlive() && !player.isSpectator() && target != player && target.isAlive() && !target.isRemoved()
				&& target.level() == player.level() && !target.isSpectator() && target.isPickable()
				&& !target.isAlliedTo(player) && !player.isAlliedTo(target)
				&& player.distanceToSqr(target) <= (double) GrazeHelper.SPELL_TARGET_RANGE * GrazeHelper.SPELL_TARGET_RANGE
				&& (!(target instanceof Player opponent) || PvpDuelService.canFight(player, opponent));
	}

	/** Explicit aim is attack intent, including non-hostile mobs, but never grants PvP consent. */
	@Nullable
	private static LivingEntity selectAimedTarget(ServerPlayer player) {
		if (!SpellPermissionService.canCast(player) || !GrazeHelper.canReceiveDanmaku(player)) return null;
		Vec3 start = player.getEyePosition();
		Vec3 ray = player.getViewVector(1).scale(GrazeHelper.SPELL_TARGET_RANGE);
		var hit = ProjectileUtil.getEntityHitResult(player, start, start.add(ray),
				player.getBoundingBox().expandTowards(ray).inflate(1),
				entity -> entity instanceof LivingEntity living && !entity.isSpectator()
						&& GrazeHelper.canAimSpellAt(player, living),
				(double) GrazeHelper.SPELL_TARGET_RANGE * GrazeHelper.SPELL_TARGET_RANGE);
		if (hit == null || !(hit.getEntity() instanceof LivingEntity target) || !isReachableTarget(player, target)) return null;
		// A Shooter's owner can make it friendly even when the entity itself has no team.
		if (target instanceof ShooterEntity && !GrazeHelper.isValidPlayerSpellTarget(player, target)) return null;
		GrazeCapability.HOLDER.get(player).selectDanmakuTarget(target);
		return GrazeHelper.isValidPlayerSpellTarget(player, target) ? target : null;
	}

	/** Follow the same ray used by the held card's client-side highlight. */
	public static void updateHeldCardAim(ServerPlayer player) {
		if (!SpellContainer.hasActiveSpell(player)) return;
		LivingEntity target = selectAimedTarget(player);
		if (target != null) CARD_AIM_TARGETS.put(player.getUUID(), target.getUUID());
	}

	public static boolean setEnabled(ServerPlayer player, boolean enabled) {
		if (enabled && !YHStgApi.isInDanmakuSession(player)) {
			sync(player, false, ClassicControlSyncToClient.NOTICE_NONE);
			player.displayClientMessage(YHLangData.CLASSIC_CONTROL_COMBAT_ONLY.get(), true);
			return false;
		}
		if (enabled) {
			ENABLED.add(player.getUUID());
		} else {
			ENABLED.remove(player.getUUID());
			SPELL_AIM_TARGETS.remove(player.getUUID());
		}
		sync(player, enabled, enabled
				? ClassicControlSyncToClient.NOTICE_ENABLED
				: ClassicControlSyncToClient.NOTICE_DISABLED);
		return true;
	}

	public static void tick(ServerPlayer player) {
		isLowSpeed(player);
		getSpellAimTarget(player);
		if (isEnabled(player) && (!player.isAlive() || !YHStgApi.isInDanmakuSession(player))) {
			setEnabled(player, false);
		}
	}

	/** Removes transient state without presenting a toggle message. */
	public static void reset(ServerPlayer player) {
		SPELL_AIM_TARGETS.remove(player.getUUID());
		PLAYER_LOCK_TARGETS.remove(player.getUUID());
		CARD_AIM_TARGETS.remove(player.getUUID());
		FOCUS_INPUT.remove(player.getUUID());
		boolean removed = ENABLED.remove(player.getUUID());
		if (removed || GrazeCapability.HOLDER.get(player).getActiveNonSpellCardKey() != null) {
			SpellContainer.clearActiveNonSpell(player);
		}
		sync(player, false, ClassicControlSyncToClient.NOTICE_NONE);
		syncPlayerLock(player, null);
	}

	public static void clearAll() {
		SPELL_AIM_TARGETS.clear();
		PLAYER_LOCK_TARGETS.clear();
		CARD_AIM_TARGETS.clear();
		FOCUS_INPUT.clear();
		ENABLED.clear();
	}

	public static void handleInput(ServerPlayer player, int action) {
		if (action == ClassicControlRequestToServer.FOCUS_ON) {
			if (canUseFocus(player, isEnabled(player))) {
				FOCUS_INPUT.put(player.getUUID(), new FocusInput(player, player.level().getGameTime()
						+ ClassicControlRequestToServer.FOCUS_REFRESH_TICKS * 3L));
			} else {
				FOCUS_INPUT.remove(player.getUUID());
			}
			return;
		}
		if (action == ClassicControlRequestToServer.FOCUS_OFF) {
			FOCUS_INPUT.remove(player.getUUID());
			return;
		}
		if (action == ClassicControlRequestToServer.TOGGLE_COMBAT) {
			if (!player.isAlive() || player.isSpectator()) return;
			if (GrazeHelper.tryToggleManualCombat(player) && !YHStgApi.isInDanmakuSession(player)) {
				// Clear classic input immediately without replacing the combat-exit notice.
				reset(player);
			}
			return;
		}
		if (action == ClassicControlRequestToServer.TOGGLE_MODE) {
			setEnabled(player, !isEnabled(player));
			return;
		}
		if (action == ClassicControlRequestToServer.NON_SPELL_OFF) {
			SpellContainer.clearActiveNonSpell(player);
			return;
		}
		if (!player.isAlive() || player.isSpectator()) return;
		switch (action) {
			case ClassicControlRequestToServer.NON_SPELL_ON -> enableNonSpell(player);
			case ClassicControlRequestToServer.CAST_NEXT_SPELL -> {
				if (!GrazeHelper.forbidDanmaku(player) && !GrazeHelper.findSpellCard(player).isEmpty()) {
					selectAimedTarget(player);
				}
				boolean cast = YHStgApi.isInDanmakuSession(player)
						? YHStgApi.tryManualBomb(player) : GrazeHelper.castSpell(player);
				if (!cast) {
					player.displayClientMessage(YHLangData.CLASSIC_CONTROL_NO_SPELL.get(), true);
				}
			}
			default -> {
			}
		}
	}

	private static void enableNonSpell(ServerPlayer player) {
		if (GrazeCapability.HOLDER.get(player).getActiveNonSpellCardKey() != null) return;
		ItemStack stack = GrazeHelper.findNonSpell(player);
		if (!(stack.getItem() instanceof DynamicSpellItem spell)) {
			player.displayClientMessage(YHLangData.CLASSIC_CONTROL_NO_NON_SPELL.get(), true);
			return;
		}
		// This is a held fire state, so item cooldown must not gate or outlive a key edge.
		selectAimedTarget(player);
		spell.castSpell(stack, player, !player.getAbilities().instabuild, false);
	}

	private static void sync(ServerPlayer player, boolean enabled, int notice) {
		YoukaisHomecoming.HANDLER.toClientPlayer(new ClassicControlSyncToClient(enabled, notice), player);
	}
}
