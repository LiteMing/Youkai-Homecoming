package dev.xkmc.youkaishomecoming.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightClient;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Abilities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LocalPlayer.class)
public abstract class CombatFlightInputMixin {

	@WrapOperation(method = "aiStep", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Abilities;getFlyingSpeed()F"))
	private float youkaishomecoming$skipFlightLiftAcceleration(Abilities abilities, Operation<Float> original) {
		return CombatFlightClient.usesManualFlight((LocalPlayer) (Object) this) ? 0.0F : original.call(abilities);
	}
}
