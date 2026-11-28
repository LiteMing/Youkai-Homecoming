package dev.xkmc.youkaishomecoming.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightClient;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
public abstract class CombatFlightTravelMixin {

	@WrapOperation(method = "handleRelativeFrictionAndCalculateMovement", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;moveRelative(FLnet/minecraft/world/phys/Vec3;)V"))
	private void youkaishomecoming$skipFlightAcceleration(LivingEntity entity, float speed, Vec3 input, Operation<Void> original) {
		if (!(entity instanceof LocalPlayer player) || !CombatFlightClient.usesManualFlight(player)) {
			original.call(entity, speed, input);
		}
	}

	@WrapOperation(method = "handleRelativeFrictionAndCalculateMovement", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"))
	private void youkaishomecoming$addManualFlightStep(LivingEntity entity, MoverType type, Vec3 velocity, Operation<Void> original) {
		if (entity instanceof LocalPlayer player && CombatFlightClient.usesManualFlight(player)) {
			velocity = velocity.add(CombatFlightClient.consumeMovement(player));
		}
		original.call(entity, type, velocity);
	}
}
