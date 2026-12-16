package dev.xkmc.youkaishomecoming.content.item.danmaku;

import dev.xkmc.youkaishomecoming.compat.stg.YHStgApi;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertifiedSpellValidator;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellCardType;
import dev.xkmc.youkaishomecoming.content.spell.payment.PaymentResult;
import dev.xkmc.youkaishomecoming.content.spell.payment.SpellCostContext;
import dev.xkmc.youkaishomecoming.content.spell.payment.SpellPaymentRouter;
import dev.xkmc.youkaishomecoming.init.data.YHLangData;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Unified spell-card cast cost shared by every ISpellItem implementation.
 * Routes through the replaceable payment system (design doc §14):
 * inside STG danmaku combat a bomb is spent, outside combat player XP levels.
 * Returns false and notifies the player when the cost cannot be paid.
 * <p>
 * Historical behavior (context selection, messages, units) is preserved exactly;
 * only the deduction path now goes through SpellPaymentRouter so KubeJS scripts
 * may replace the provider or take over the payment.
 */
public final class SpellItemCost {

	private SpellItemCost() {
	}

	public static boolean tryPay(ServerPlayer sp, int durationTicks) {
		return tryPay(sp, durationTicks, SpellCardType.NORMAL);
	}

	public static boolean tryPay(ServerPlayer sp, int durationTicks, SpellCardType type) {
		return pay(sp, durationTicks, type).success();
	}

	public static PaymentResult pay(ServerPlayer sp, int durationTicks, SpellCardType type) {
		return pay(sp, durationTicks, type, YHStgApi.isInDanmakuSession(sp)
				? SpellCostContext.SPELL_CAST_STG : SpellCostContext.SPELL_CAST_NON_STG);
	}

	public static PaymentResult pay(ServerPlayer sp, int durationTicks, SpellCardType type, SpellCostContext context) {
		long costUnits = scaleTypeCost(unitsForDuration(durationTicks, context), type, context);
		return payUnits(sp, costUnits, context);
	}

	/** Certificate costs are stored in the XP scale; convert only when paid as Bomb. */
	public static boolean tryPayCertifiedUnits(ServerPlayer sp, long certificateUnits, SpellCardType type) {
		return payCertifiedUnits(sp, certificateUnits, type).success();
	}

	public static PaymentResult payCertifiedUnits(ServerPlayer sp, long certificateUnits, SpellCardType type) {
		return payCertifiedUnits(sp, certificateUnits, type, YHStgApi.isInDanmakuSession(sp)
				? SpellCostContext.SPELL_CAST_STG : SpellCostContext.SPELL_CAST_NON_STG);
	}

	public static PaymentResult payCertifiedUnits(ServerPlayer sp, long certificateUnits, SpellCardType type,
			SpellCostContext context) {
		return payUnits(sp, certifiedUnitsForContext(certificateUnits, type, context), context);
	}

	/** Shared by payment and the server's certification cost display. */
	public static long certifiedUnitsForContext(long certificateUnits, SpellCardType type, SpellCostContext context) {
		long units = certificateUnits;
		if (type == SpellCardType.TIMEOUT_SPELL && context == SpellCostContext.SPELL_CAST_STG) {
			double xp = YHModConfig.COMMON.timeoutSpellXpCostMultiplier.get();
			double bomb = YHModConfig.COMMON.timeoutSpellBombCostMultiplier.get();
			units = scaleWithMinimum(certificateUnits, bomb / xp, 100);
		}
		return units;
	}

	public static long scaleTypeCost(long units, SpellCardType type, SpellCostContext context) {
		if (type != SpellCardType.TIMEOUT_SPELL) return units;
		double multiplier = context == SpellCostContext.SPELL_CAST_STG
				? YHModConfig.COMMON.timeoutSpellBombCostMultiplier.get()
				: YHModConfig.COMMON.timeoutSpellXpCostMultiplier.get();
		return scaleWithMinimum(units, multiplier,
				context == SpellCostContext.SPELL_CAST_STG ? 100 : 20);
	}

	private static long scaleWithMinimum(long units, double multiplier, long minimum) {
		if (units <= 0) return 0;
		return Math.max(minimum, (long) Math.ceil(units * multiplier));
	}

	/** Returns the abstract cast cost used by the payment providers. */
	public static long unitsForDuration(int durationTicks, SpellCostContext context) {
		return durationTicks >= 0
				// duration-driven cost: 1 bomb / 5 XP baseline, +0.2 / +1 per 20 ticks
				? dev.xkmc.youkaishomecoming.content.spell.payment.CastCost.unitsForDuration(durationTicks)
				: legacyConfigUnits(context);
	}

	/**
	 * Estimates a stack's cast cost for selection and UI. Certified cards carry
	 * an immutable quote; dynamic cards otherwise derive it from their duration.
	 * The final payment remains authoritative at the cast boundary.
	 */
	public static long getStackCostUnits(ItemStack stack, boolean inCombat) {
		if (CertifiedSpellValidator.isCertified(stack)) {
			return CertifiedSpellValidator.getCertifiedCost(stack);
		}
		if (stack.getItem() instanceof DynamicSpellItem) {
			SpellDefinition definition = DynamicSpellItem.getSpellDefinition(stack);
			if (definition != null) {
				int duration = DynamicSpellItem.getStackDuration(stack);
				if (duration < 0) {
					duration = definition.itemForm.duration();
				}
				return unitsForDuration(duration,
						inCombat ? SpellCostContext.SPELL_CAST_STG : SpellCostContext.SPELL_CAST_NON_STG);
			}
		}
		return unitsForDuration(0,
				inCombat ? SpellCostContext.SPELL_CAST_STG : SpellCostContext.SPELL_CAST_NON_STG);
	}

	/** Final units after card-type multipliers for server selection and client projection. */
	public static long getPayableStackCostUnits(ItemStack stack, boolean inCombat) {
		SpellCardType type = stack.getItem() instanceof DynamicSpellItem
				? DynamicSpellItem.getCardType(stack) : SpellCardType.NORMAL;
		if (type == SpellCardType.NON_SPELL || type == SpellCardType.LAST_SPELL) return 0;
		long units = getStackCostUnits(stack, inCombat);
		SpellCostContext context = inCombat
				? SpellCostContext.SPELL_CAST_STG : SpellCostContext.SPELL_CAST_NON_STG;
		if (CertifiedSpellValidator.isCertified(stack)) {
			return certifiedUnitsForContext(units, type, context);
		}
		return scaleTypeCost(units, type, context);
	}

	/** Server-side preflight for automatic card selection. */
	public static boolean canAfford(ServerPlayer player, ItemStack stack) {
		return canAfford(player, stack, false);
	}

	/**
	 * Entry itself is free: a complete card qualifies regardless of the price of casting it
	 * until a real youkai/PvP opponent session exists. Then affordability uses the normal
	 * Bomb quote. Manual "forced" combat alone is not an opponent session, so the manual-mode
	 * upkeep that re-checks availability every tick keeps agreeing with the entry decision.
	 * A Last Spell still obeys its readiness rules.
	 */
	public static boolean canAffordCombatEntry(ServerPlayer player, ItemStack stack) {
		return canAfford(player, stack, true);
	}

	private static boolean canAfford(ServerPlayer player, ItemStack stack, boolean forCombatEntry) {
		if (player.getAbilities().instabuild) return true;
		SpellCardType type = stack.getItem() instanceof DynamicSpellItem
				? DynamicSpellItem.getCardType(stack) : SpellCardType.NORMAL;
		if (type == SpellCardType.NON_SPELL) return true;
		if (type == SpellCardType.LAST_SPELL) {
			var cap = dev.xkmc.youkaishomecoming.content.capability.GrazeCapability.HOLDER.get(player);
			// New combat resets the per-combat use flag, but never its cooldown.
			// Actual casting still requires an active combat through canActivateLastSpell().
			return (forCombatEntry && !cap.isInDanmakuCombat()
					? cap.getLastSpellCooldownTicks() <= 0 : cap.canActivateLastSpell())
					&& !dev.xkmc.youkaishomecoming.content.spell.item.SpellContainer.hasActiveSpellCard(player);
		}
		// Forced manual combat is not an opponent session. Without this split the in-combat
		// Bomb quote flips the answer one tick after entry, and the manual-mode upkeep
		// ("do not strand a player after their last card ends") evicts the player.
		if (forCombatEntry && !dev.xkmc.youkaishomecoming.content.capability.GrazeCapability.HOLDER.get(player)
				.hasActiveOpponentSession()) {
			return true;
		}
		boolean inCombat = YHStgApi.isInDanmakuSession(player);
		SpellCostContext context = inCombat
				? SpellCostContext.SPELL_CAST_STG : SpellCostContext.SPELL_CAST_NON_STG;
		long units = getPayableStackCostUnits(stack, inCombat);
		return SpellPaymentRouter.quote(player, units, context).canAfford(player);
	}

	/** Pays a pre-validated certificate cost without recomputing it from mutable NBT. */
	public static boolean tryPayUnits(ServerPlayer sp, long costUnits) {
		return payUnits(sp, costUnits).success();
	}

	/** Pays a pre-validated cost and returns the receipt so callers can refund on spawn failure. */
	public static PaymentResult payUnits(ServerPlayer sp, long costUnits) {
		return payUnits(sp, costUnits, YHStgApi.isInDanmakuSession(sp)
				? SpellCostContext.SPELL_CAST_STG : SpellCostContext.SPELL_CAST_NON_STG);
	}

	private static PaymentResult payUnits(ServerPlayer sp, long costUnits, SpellCostContext context) {
		PaymentResult result = SpellPaymentRouter.pay(sp, costUnits, context);
		if (result.success()) {
			return result;
		}
		if (context == SpellCostContext.SPELL_CAST_STG) {
			sp.displayClientMessage(YHLangData.SPELL_COST_NO_BOMB.get(
					String.format(java.util.Locale.ROOT, "%.1f", costUnits / 100.0),
					String.format(java.util.Locale.ROOT, "%.1f", YHStgApi.getBomb(sp))), false);
		} else {
			sp.displayClientMessage(YHLangData.SPELL_COST_NO_XP.get(
					Math.max(1, (costUnits + 19) / 20), sp.experienceLevel), false);
		}
		return result;
	}

	/** Legacy fixed config cost (used by cards without a declared duration). */
	private static long legacyConfigUnits(SpellCostContext context) {
		return context == SpellCostContext.SPELL_CAST_STG
				? YHModConfig.COMMON.spellBombCost.get() * 100L
				: YHModConfig.COMMON.spellXpCost.get() * 20L;
	}

	public static void appendCostTooltip(List<Component> list, int durationTicks) {
		if (durationTicks >= 0) {
			long units = dev.xkmc.youkaishomecoming.content.spell.payment.CastCost.unitsForDuration(durationTicks);
			double bombs = units / 100.0;
			list.add(YHLangData.SPELL_COST_BOMB.get(String.format(java.util.Locale.ROOT, "%.1f", bombs)));
			list.add(YHLangData.SPELL_COST_XP.get(Math.max(1, Math.round(units / 20.0f))));
		} else {
			// legacy cards without a declared duration: show the configured costs
			int bomb = YHModConfig.COMMON.spellBombCost.get();
			int xp = YHModConfig.COMMON.spellXpCost.get();
			if (bomb > 0) {
				list.add(YHLangData.SPELL_COST_BOMB.get(bomb));
			}
			if (xp > 0) {
				list.add(YHLangData.SPELL_COST_XP.get(xp));
			}
		}
	}

	public static void appendCostTooltip(List<Component> list, ItemStack stack, int durationTicks) {
		SpellCardType type = stack.getItem() instanceof DynamicSpellItem
				? DynamicSpellItem.getCardType(stack) : SpellCardType.NORMAL;
		if (type == SpellCardType.NON_SPELL) {
			list.add(Component.translatable("youkaishomecoming.tooltip.spell_cost_non_spell"));
			return;
		}
		if (type == SpellCardType.LAST_SPELL) {
			list.add(Component.translatable("youkaishomecoming.tooltip.spell_cost_last"));
			return;
		}
		if (type != SpellCardType.TIMEOUT_SPELL) {
			appendCostTooltip(list, durationTicks);
			return;
		}
		long xpUnits = CertifiedSpellValidator.isCertified(stack)
				? CertifiedSpellValidator.getCertifiedCost(stack)
				: scaleTypeCost(unitsForDuration(durationTicks, SpellCostContext.SPELL_CAST_NON_STG),
						SpellCardType.TIMEOUT_SPELL, SpellCostContext.SPELL_CAST_NON_STG);
		double xpMultiplier = YHModConfig.COMMON.timeoutSpellXpCostMultiplier.get();
		long bombUnits = scaleWithMinimum(xpUnits,
				YHModConfig.COMMON.timeoutSpellBombCostMultiplier.get() / xpMultiplier, 100);
		list.add(YHLangData.SPELL_COST_BOMB.get(
				String.format(java.util.Locale.ROOT, "%.1f", bombUnits / 100.0)));
		list.add(YHLangData.SPELL_COST_XP.get(Math.max(1, (xpUnits + 19) / 20)));
	}
}
