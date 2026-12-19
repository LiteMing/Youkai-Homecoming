package dev.xkmc.youkaishomecoming.mixin.client;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface LivingEntityFallFlyAccessor {

	@Accessor("fallFlyTicks")
	void yh$setFallFlyTicks(int ticks);
}
