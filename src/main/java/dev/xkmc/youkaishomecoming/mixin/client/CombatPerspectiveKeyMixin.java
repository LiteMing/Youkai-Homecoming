package dev.xkmc.youkaishomecoming.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.xkmc.youkaishomecoming.content.client.CombatControlWheelOverlay;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
public abstract class CombatPerspectiveKeyMixin {

	@WrapOperation(method = "handleKeybinds", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/KeyMapping;consumeClick()Z"))
	private boolean youkaishomecoming$interceptCombatPerspectiveKey(KeyMapping mapping, Operation<Boolean> original) {
		Minecraft mc = (Minecraft) (Object) this;
		if (mapping == mc.options.keyTogglePerspective && CombatControlWheelOverlay.capturesPerspectiveKey(mc)) {
			while (original.call(mapping)) {}
			return false;
		}
		return original.call(mapping);
	}
}
