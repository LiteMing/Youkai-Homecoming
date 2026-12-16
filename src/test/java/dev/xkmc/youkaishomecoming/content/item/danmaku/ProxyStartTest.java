package dev.xkmc.youkaishomecoming.content.item.danmaku;

import dev.xkmc.youkaishomecoming.content.spell.payment.*;

/** Runs inside CertificationRuntimeTest's registry bootstrap. */
public final class ProxyStartTest {
	public static void run() {
		checkFreePayment(new ExperiencePaymentProvider(), SpellCostContext.CERTIFICATION_START, 20);
		checkFreePayment(new PointsPaymentProvider(), SpellCostContext.CERTIFICATION_START, 10);
		checkFreePayment(new BombPaymentProvider(), SpellCostContext.SPELL_CAST_STG, 20);
		checkFreePayment(new LifePaymentProvider(), SpellCostContext.SPELL_CAST_STG, 1000);
		var receipt = new PaymentReceipt(new BombPaymentProvider(), SpellCostContext.SPELL_CAST_STG, 5);
		var paid = PaymentResult.success(receipt);
		var handled = PaymentResult.takenOver();
		attempt(false, paid, Stage.NONE, false, "spawn discard");
		attempt(true, paid, Stage.SPAWN, false, "spawn");
		attempt(true, PaymentResult.failure("insufficient"), Stage.NONE, false, "spawn pay discard");
		attempt(true, paid, Stage.PAY, false, "spawn pay refund");
		attempt(true, handled, Stage.PAY, false, "spawn pay");
		attempt(true, paid, Stage.SESSION, false, "spawn pay session refund");
		attempt(true, handled, Stage.SESSION, false, "spawn pay session");
		attempt(true, paid, Stage.NONE, true, "spawn pay session commit");
		attempt(true, handled, Stage.NONE, true, "spawn pay session commit");
	}

	// No player is supplied: a free quote, payment and refund must never read or mutate resources.
	private static void checkFreePayment(SpellPaymentProvider provider, SpellCostContext context, int unit) {
		var quote = provider.quote(null, 0, context);
		if (quote.amount() != 0 || !quote.canAfford(null)) throw new AssertionError(quote);
		var result = provider.tryPay(null, quote);
		if (!result.success() || result.receipt() == null || result.receipt().amount() != 0
				|| result.receipt().provider() != provider || result.receipt().context() != context) throw new AssertionError(result);
		provider.refund(null, result.receipt());
		if (provider.quote(null, 1, context).amount() != 1 || provider.quote(null, unit, context).amount() != 1
				|| provider.quote(null, unit + 1, context).amount() != 2) throw new AssertionError(provider);
	}

	private enum Stage { NONE, SPAWN, PAY, SESSION }

	private static void attempt(boolean spawned, PaymentResult result, Stage removeDuring,
			boolean success, String expected) {
		var events = new java.util.StringJoiner(" ");
		boolean[] removed = {false};
		boolean started = DynamicSpellItem.tryStartProxy(() -> {
			events.add("spawn");
			removed[0] = removeDuring == Stage.SPAWN;
			return spawned;
		}, () -> removed[0], () -> {
			events.add("pay");
			removed[0] = removeDuring == Stage.PAY;
			return result;
		}, () -> events.add("discard"), receipt -> {
			if (receipt != result.receipt()) throw new AssertionError("wrong refund");
			events.add("refund");
		}, () -> {
			events.add("session");
			removed[0] = removeDuring == Stage.SESSION;
		});
		if (started) events.add("commit");
		if (started != success || !events.toString().equals(expected)) throw new AssertionError(events);
	}
}
