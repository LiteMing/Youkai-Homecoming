package dev.xkmc.youkaishomecoming.content.spell.payment;

import dev.xkmc.youkaishomecoming.compat.stg.YHStgApi;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * One payment point is one unit of graze progress. The public display API
 * expresses this balance as a fraction of the next 100-point cycle.
 */
public class PointsPaymentProvider implements SpellPaymentProvider {

	@Override
	public ResourceLocation id() {
		return SpellPaymentProviders.POINTS;
	}

	@Override
	public boolean supports(ServerPlayer player, SpellCostContext context) {
		return context == SpellCostContext.CERTIFICATION_START
				|| context == SpellCostContext.CERTIFICATION_ISSUE;
	}

	@Override
	public PaymentQuote quote(ServerPlayer player, long costUnits, SpellCostContext context) {
		long points = costUnits <= 0 ? 0 : 1 + (costUnits - 1) / 10;
		return new PaymentQuote(this, context, costUnits, points, "points");
	}

	@Override
	public boolean canAfford(ServerPlayer player, PaymentQuote quote) {
		return quote.amount() <= 0 || YHStgApi.getPointsRaw(player) >= quote.amount();
	}

	@Override
	public PaymentResult tryPay(ServerPlayer player, PaymentQuote quote) {
		if (quote.amount() <= 0) {
			return PaymentResult.success(new PaymentReceipt(this, quote.context(), 0));
		}
		if (!canAfford(player, quote)) {
			return PaymentResult.failure("not enough points");
		}
		YHStgApi.addPointsRaw(player, -Math.toIntExact(quote.amount()));
		return PaymentResult.success(new PaymentReceipt(this, quote.context(), quote.amount()));
	}

	@Override
	public void refund(ServerPlayer player, PaymentReceipt receipt) {
		if (receipt.amount() <= 0) return;
		YHStgApi.addPointsRaw(player, Math.toIntExact(receipt.amount()));
	}
}
