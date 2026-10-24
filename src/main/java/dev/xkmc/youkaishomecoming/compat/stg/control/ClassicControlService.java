package dev.xkmc.youkaishomecoming.compat.stg.control;

import dev.xkmc.youkaishomecoming.compat.stg.YHStgApi;
import dev.xkmc.youkaishomecoming.content.capability.GrazeCapability;
import dev.xkmc.youkaishomecoming.content.capability.GrazeHelper;
import dev.xkmc.youkaishomecoming.content.capability.PvpDuelService;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.content.spell.item.SpellContainer;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import dev.xkmc.youkaishomecoming.init.data.YHLangData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Server-owned, memory-only state for classic planar controls. */
public final class ClassicControlService {

	private static final Set<UUID> ENABLED = new HashSet<>();
	private static final Set<UUID> HINTED = new HashSet<>();
	private static final Map<UUID, UUID> SPELL_AIM_TARGETS = new HashMap<>();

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

	@Nullable
	public static LivingEntity getSpellAimTarget(@Nullable Player player) {
		if (!(player instanceof ServerPlayer sp)) return null;
		UUID id = SPELL_AIM_TARGETS.get(sp.getUUID());
		if (id == null) return null;
		if (sp.serverLevel().getEntity(id) instanceof LivingEntity target && canAimAt(sp, target)) return target;
		SPELL_AIM_TARGETS.remove(sp.getUUID());
		return null;
	}

	private static boolean canAimAt(ServerPlayer player, LivingEntity target) {
		return isEnabled(player) && player.isAlive() && !player.isSpectator()
				&& YHStgApi.isInDanmakuSession(player) && !target.isSpectator() && target.isPickable()
				&& !target.isAlliedTo(player) && GrazeHelper.isValidPlayerSpellTarget(player, target)
				&& player.distanceToSqr(target) <= (double) GrazeHelper.SPELL_TARGET_RANGE * GrazeHelper.SPELL_TARGET_RANGE
				&& (!(target instanceof Player opponent) || PvpDuelService.canFight(player, opponent));
	}

	public static boolean setEnabled(ServerPlayer player, boolean enabled) {
		if (enabled && !YHStgApi.isInDanmakuSession(player)) {
			sync(player, false, ClassicControlSyncToClient.NOTICE_NONE);
			player.displayClientMessage(YHLangData.CLASSIC_CONTROL_COMBAT_ONLY.get(), true);
			return false;
		}
		if (enabled) {
			ENABLED.add(player.getUUID());
			HINTED.add(player.getUUID());
		} else {
			ENABLED.remove(player.getUUID());
			SPELL_AIM_TARGETS.remove(player.getUUID());
			if (YHStgApi.isInDanmakuSession(player)) HINTED.add(player.getUUID());
			else HINTED.remove(player.getUUID());
		}
		sync(player, enabled, enabled
				? ClassicControlSyncToClient.NOTICE_ENABLED
				: ClassicControlSyncToClient.NOTICE_DISABLED);
		return true;
	}

	public static void tick(ServerPlayer player) {
		getSpellAimTarget(player);
		boolean inCombat = player.isAlive() && YHStgApi.isInDanmakuSession(player);
		if (isEnabled(player) && !inCombat) {
			setEnabled(player, false);
			return;
		}
		if (!inCombat) {
			HINTED.remove(player.getUUID());
		} else if (!isEnabled(player) && HINTED.add(player.getUUID())) {
			sync(player, false, ClassicControlSyncToClient.NOTICE_AVAILABLE);
		}
	}

	/** Removes transient state without presenting a toggle message. */
	public static void reset(ServerPlayer player) {
		SPELL_AIM_TARGETS.remove(player.getUUID());
		boolean removed = ENABLED.remove(player.getUUID());
		HINTED.remove(player.getUUID());
		if (removed || GrazeCapability.HOLDER.get(player).getActiveNonSpellCardKey() != null) {
			SpellContainer.clearActiveNonSpell(player);
		}
		sync(player, false, ClassicControlSyncToClient.NOTICE_NONE);
	}

	public static void clearAll() {
		SPELL_AIM_TARGETS.clear();
		ENABLED.clear();
		HINTED.clear();
	}

	public static void handleInput(ServerPlayer player, int action) {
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
		if (!YHStgApi.isInDanmakuSession(player)) return;
		switch (action) {
			case ClassicControlRequestToServer.NON_SPELL_ON -> enableNonSpell(player);
			case ClassicControlRequestToServer.CAST_NEXT_SPELL -> {
				if (!YHStgApi.tryManualBomb(player)) {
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
		spell.castSpell(stack, player, !player.getAbilities().instabuild, false);
	}

	private static void sync(ServerPlayer player, boolean enabled, int notice) {
		YoukaisHomecoming.HANDLER.toClientPlayer(new ClassicControlSyncToClient(enabled, notice), player);
	}
}
