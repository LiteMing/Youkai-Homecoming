package dev.xkmc.youkaishomecoming.compat.kubejs;

import dev.xkmc.youkaishomecoming.compat.kubejs.spell.DynamicSpellCastEventJS;
import dev.xkmc.youkaishomecoming.compat.kubejs.spell.DynamicSpellSingleUseEventJS;
import dev.xkmc.youkaishomecoming.compat.kubejs.spell.CertificationEventJS;
import dev.xkmc.youkaishomecoming.compat.kubejs.spell.SpellPaymentEventJS;
import dev.xkmc.youkaishomecoming.compat.kubejs.spell.YHSpellKubeJSEvents;
import dev.xkmc.youkaishomecoming.content.spell.payment.PaymentQuote;
import dev.xkmc.youkaishomecoming.content.spell.payment.SpellCostContext;
import dev.xkmc.youkaishomecoming.content.spell.payment.SpellPaymentProvider;
import dev.xkmc.youkaishomecoming.content.spell.certification.CertificationState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Optional KubeJS boundary. Core classes call this only after ModList checks. */
public final class KubeJSOptionalBridge {
	private KubeJSOptionalBridge() {}

	public static boolean allowDynamicSpellCast(ServerPlayer player, ItemStack stack,
			ResourceLocation spellId, boolean singleUse, boolean consume, boolean cooldown) {
		if (!YHSpellKubeJSEvents.DYNAMIC_SPELL_CAST.hasListeners()) return true;
		var event = new DynamicSpellCastEventJS(player, stack, spellId, singleUse, consume, cooldown);
		return !YHSpellKubeJSEvents.DYNAMIC_SPELL_CAST.post(event).interruptFalse();
	}

	public static void postDynamicSpellSingleUse(ServerPlayer player, ItemStack consumed,
			ResourceLocation spellId) {
		if (!YHSpellKubeJSEvents.DYNAMIC_SPELL_SINGLE_USE.hasListeners()) return;
		YHSpellKubeJSEvents.DYNAMIC_SPELL_SINGLE_USE.post(
				new DynamicSpellSingleUseEventJS(player, consumed, spellId));
	}

	public static PaymentHook beforePayment(ServerPlayer player, SpellCostContext context,
			long costUnits, SpellPaymentProvider provider) {
		if (!YHSpellKubeJSEvents.SPELL_PAYMENT.hasListeners()) {
			return new PaymentHook(false, false, provider);
		}
		var event = new SpellPaymentEventJS(player, context, costUnits, provider);
		if (YHSpellKubeJSEvents.SPELL_PAYMENT.post(event).interruptFalse()) {
			return new PaymentHook(true, false, provider);
		}
		return new PaymentHook(false, event.handled(), event.provider());
	}

	public static PaymentQuote afterQuote(ServerPlayer player, SpellCostContext context,
			long costUnits, SpellPaymentProvider provider, PaymentQuote quote) {
		if (!YHSpellKubeJSEvents.SPELL_PAYMENT.hasListeners()) return quote;
		var event = new SpellPaymentEventJS(player, context, costUnits, provider);
		event.setQuote(quote);
		YHSpellKubeJSEvents.SPELL_PAYMENT.post(event);
		return event.quote() != null ? event.quote() : quote;
	}

	public static void postCertification(ServerPlayer player, CertificationState state,
			String definitionHash, String failReason) {
		if (!YHSpellKubeJSEvents.CERTIFICATION.hasListeners()) return;
		YHSpellKubeJSEvents.CERTIFICATION.post(new CertificationEventJS(
				player, state, definitionHash, failReason));
	}

	public record PaymentHook(boolean rejected, boolean handled, SpellPaymentProvider provider) {}
}
