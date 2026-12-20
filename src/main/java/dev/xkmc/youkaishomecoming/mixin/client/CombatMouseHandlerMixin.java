package dev.xkmc.youkaishomecoming.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatFlightCameraClient;
import dev.xkmc.youkaishomecoming.compat.stg.control.CombatMouseMovementClient;
import dev.xkmc.youkaishomecoming.content.client.CombatControlWheelOverlay;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MouseHandler.class)
public abstract class CombatMouseHandlerMixin {

	@WrapOperation(
			method = "turnPlayer",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V")
	)
	private void youkaishomecoming$combatMouseTurn(LocalPlayer player, double yawDelta, double pitchDelta, Operation<Void> original) {
		if (CombatControlWheelOverlay.handleMouseDelta(yawDelta, pitchDelta)) {
			return;
		}
		if (CombatMouseMovementClient.handleMouseDelta(player, yawDelta, pitchDelta)) {
			return;
		}
		if (CombatFlightCameraClient.handleMouseDelta(player, yawDelta, pitchDelta)) {
			return;
		}
		original.call(player, yawDelta, pitchDelta);
	}
}
