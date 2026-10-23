package dev.xkmc.youkaishomecoming.mixin.client;

import dev.xkmc.youkaishomecoming.content.capability.PvpDuelInviteClientState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public class PvpDuelGlowMixin {
	@Inject(method = "shouldEntityAppearGlowing", at = @At("RETURN"), cancellable = true)
	private void youkaiHomecoming$pvpInviteGlow(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (PvpDuelInviteClientState.isOpponent(entity.getUUID())) cir.setReturnValue(true);
	}
}
