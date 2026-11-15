package dev.xkmc.youkaishomecoming.content.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;

/** Surface-relative floating, ported from GensokyoLegacy under LGPL-2.1. */
public final class FloatingEffect extends MobEffect {

	public FloatingEffect() {
		super(MobEffectCategory.BENEFICIAL, 0xA8E8EE);
	}

	@Override
	public void applyEffectTick(LivingEntity entity, int amplifier) {
		entity.fallDistance = 0;
	}

	@Override
	public boolean isDurationEffectTick(int duration, int amplifier) {
		return true;
	}
}
