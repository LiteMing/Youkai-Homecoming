package dev.xkmc.youkaishomecoming.content.spell.spellcard;

import dev.xkmc.l2serial.serialization.SerialClass;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.IYHDanmaku;
import dev.xkmc.youkaishomecoming.content.spell.action.ShowSpellCardAction;
import dev.xkmc.youkaishomecoming.content.spell.action.ShowSpellTitleAction;
import dev.xkmc.youkaishomecoming.content.spell.difficulty.DifficultyModifiers;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellContext;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRegistry;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import org.jetbrains.annotations.Nullable;

@SerialClass
public class SpellCardWrapper extends SpellCard {

	@SerialClass.SerialField
	public String modelId;

	@SerialClass.SerialField
	@Nullable
	public ResourceLocation spellId;

	@SerialClass.SerialField
	public SpellCard card;
	private SpellCard presentedCard;

	@Override
	public void tick(CardHolder holder) {
		if (card != null && presentedCard != card) {
			presentedCard = card;
			dev.xkmc.youkaishomecoming.compat.ysm.YsmPresentationRuntime.spellStarted(holder);
			showDeclaration(holder);
		}
		super.tick(holder);
		if (card != null) card.tick(holder);
	}

	private void showDeclaration(CardHolder holder) {
		if (spellId == null || holder.self().level().isClientSide()) return;
		var definition = SpellRegistry.getDefault(spellId);
		if (definition == null) return;
		var phase = definition.getPhase(definition.entryPhase);
		if (phase == null || phase.onEnter.isEmpty()) return;
		var context = new SpellContext(holder, definition, new SpellRuntime(definition), DifficultyModifiers.DEFAULT);
		for (var action : phase.onEnter) {
			if (action instanceof ShowSpellTitleAction || action instanceof ShowSpellCardAction) action.execute(context);
		}
	}

	@Override
	public void reset() {
		presentedCard = null;
		if (card != null) card.reset();
	}

	@Nullable
	public String getModelId() {
		return modelId;
	}

	public void hurt(CardHolder holder, DamageSource source, float amount) {
		if (card != null) card.hurt(holder, source, amount);
	}

	@Override
	public DamageSource getDanmakuDamageSource(IYHDanmaku danmaku) {
		if (card != null) return card.getDanmakuDamageSource(danmaku);
		return super.getDanmakuDamageSource(danmaku);
	}
}
