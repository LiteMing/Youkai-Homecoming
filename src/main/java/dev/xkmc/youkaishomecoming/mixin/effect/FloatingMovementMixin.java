package dev.xkmc.youkaishomecoming.mixin.effect;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.xkmc.youkaishomecoming.content.effect.FloatingMovement;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class FloatingMovementMixin {

	@WrapOperation(method = "travel", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/ai/attributes/AttributeInstance;getValue()D"))
	private double youkaishomecoming$floatingGravity(AttributeInstance attribute, Operation<Double> original) {
		double value = original.call(attribute);
		return attribute.getAttribute() == ForgeMod.ENTITY_GRAVITY.get()
				? FloatingMovement.gravity((LivingEntity) (Object) this, value) : value;
	}

	@WrapOperation(method = "getFrictionInfluencedSpeed", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;getFlyingSpeed()F"))
	private float youkaishomecoming$floatingControl(LivingEntity entity, Operation<Float> original) {
		return FloatingMovement.airControl(entity, original.call(entity));
	}

	@Inject(method = "travel", at = @At("TAIL"))
	private void youkaishomecoming$floatingBrake(Vec3 input, CallbackInfo ci) {
		FloatingMovement.brakeDescent((LivingEntity) (Object) this);
	}
}
