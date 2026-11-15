package dev.xkmc.youkaishomecoming.mixin.client;

import dev.xkmc.youkaishomecoming.content.capability.PvpDuelInviteClientState;
import dev.xkmc.youkaishomecoming.content.client.SpellTargetHighlightClient;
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
		if (SpellTargetHighlightClient.shouldSuppressTargetMark(entity)) {
			cir.setReturnValue(false);
		} else if (PvpDuelInviteClientState.isOpponent(entity.getUUID())
				|| SpellTargetHighlightClient.shouldHighlight(entity)) cir.setReturnValue(true);
	}
}
