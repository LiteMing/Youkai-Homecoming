package dev.xkmc.youkaishomecoming.content.spell.action;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;

import java.util.List;

/** Explicit operator-only scope whose emissions do not consume performance budgets. */
public record PerformanceExemptAction(List<SpellAction> body) implements SpellAction {

	public static final Codec<PerformanceExemptAction> CODEC = RecordCodecBuilder.create(i -> i.group(
			SpellAction.CODEC.listOf().fieldOf("body").forGetter(PerformanceExemptAction::body)
	).apply(i, PerformanceExemptAction::new));

	@Override
	public void execute(SpellContext ctx) {
		ctx.executeList(body);
	}
}
