package dev.xkmc.youkaishomecoming.mixin.client;

import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightGlideClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatGlideRenderScope;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class CombatGlideRenderFlagMixin {

	@Inject(method = "isFallFlying", at = @At("HEAD"), cancellable = true)
	private void youkaishomecoming$visualFallFlyingFlag(CallbackInfoReturnable<Boolean> cir) {
		if (CombatGlideRenderScope.isActive() && (Object) this instanceof LocalPlayer player
				&& CombatFlightGlideClient.isVisualGlideActive(player)) {
			cir.setReturnValue(Boolean.TRUE);
		}
	}
}
