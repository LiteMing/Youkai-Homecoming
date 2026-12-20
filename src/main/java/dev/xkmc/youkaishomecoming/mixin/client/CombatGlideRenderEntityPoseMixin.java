package dev.xkmc.youkaishomecoming.mixin.client;

import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightGlideClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatGlideRenderScope;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class CombatGlideRenderEntityPoseMixin {

	@Inject(method = "getPose", at = @At("HEAD"), cancellable = true)
	private void youkaishomecoming$visualGlidePose(CallbackInfoReturnable<Pose> cir) {
		if (CombatGlideRenderScope.isActive() && (Object) this instanceof LocalPlayer player
				&& CombatFlightGlideClient.isVisualGlideActive(player)) {
			cir.setReturnValue(Pose.FALL_FLYING);
		}
	}
}
