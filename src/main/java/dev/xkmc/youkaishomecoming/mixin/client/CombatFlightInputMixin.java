package dev.xkmc.youkaishomecoming.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Abilities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalPlayer.class)
public abstract class CombatFlightInputMixin {

	@WrapOperation(method = "aiStep", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Abilities;getFlyingSpeed()F"))
	private float youkaishomecoming$skipFlightLiftAcceleration(Abilities abilities, Operation<Float> original) {
		return CombatFlightClient.usesManualFlight((LocalPlayer) (Object) this) ? 0.0F : original.call(abilities);
	}

	@Inject(method = "getViewYRot", at = @At("RETURN"), cancellable = true)
	private void youkaishomecoming$interpolateLockedViewYaw(float partialTick, CallbackInfoReturnable<Float> cir) {
		Minecraft mc = Minecraft.getInstance();
		if (partialTick < 1.0f && (Object) this == mc.player && CombatFlightClient.mouseFlightAimTarget(mc) != null) {
			cir.setReturnValue(Mth.rotLerp(partialTick, mc.player.yRotO, cir.getReturnValueF()));
		}
	}

	@Inject(method = "getViewXRot", at = @At("RETURN"), cancellable = true)
	private void youkaishomecoming$interpolateLockedViewPitch(float partialTick, CallbackInfoReturnable<Float> cir) {
		Minecraft mc = Minecraft.getInstance();
		if (partialTick < 1.0f && (Object) this == mc.player && CombatFlightClient.mouseFlightAimTarget(mc) != null) {
			cir.setReturnValue(Mth.lerp(partialTick, mc.player.xRotO, cir.getReturnValueF()));
		}
	}

	@Inject(method = "aiStep", at = @At("TAIL"))
	private void youkaishomecoming$keepOmnidirectionalSprint(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
		LocalPlayer self = (LocalPlayer) (Object) this;
		if (CombatFlightClient.isOmnidirectionalSprintActive(self) && !self.isSprinting()) {
			self.setSprinting(true);
		}
	}
}
