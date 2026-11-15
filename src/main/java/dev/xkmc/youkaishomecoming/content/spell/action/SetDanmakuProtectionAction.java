package dev.xkmc.youkaishomecoming.content.spell.action;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.xkmc.youkaishomecoming.content.capability.DanmakuProtection;
import dev.xkmc.youkaishomecoming.content.spell.definition.NumberProvider;
import dev.xkmc.youkaishomecoming.content.spell.preview.PreviewCardHolder;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import dev.xkmc.youkaishomecoming.content.spell.spellcard.CardHolder;

/** Grants contact protection to the actual caster without pausing movement or firing. */
public record SetDanmakuProtectionAction(NumberProvider duration) implements SpellAction {

	public static final Codec<SetDanmakuProtectionAction> CODEC = RecordCodecBuilder.create(i -> i.group(
			NumberProvider.CODEC.fieldOf("duration").forGetter(SetDanmakuProtectionAction::duration)
	).apply(i, SetDanmakuProtectionAction::new));

	@Override
	public void execute(SpellContext ctx) {
		double value = duration.get(ctx);
		int ticks = Double.isFinite(value) ? Math.max(0, (int) value) : 0;
		CardHolder holder = ctx.holder();
		while (holder instanceof TrailCardHolder trail) holder = trail.delegate();
		if (holder instanceof PreviewCardHolder preview) {
			preview.setDanmakuProtection(ctx.protectionSource(), ticks);
		} else if (holder != null && !holder.self().level().isClientSide()) {
			DanmakuProtection.grantSpell(ctx, ticks);
		}
	}
}
