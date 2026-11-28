package dev.xkmc.youkaishomecoming.mixin.client;

import dev.xkmc.youkaishomecoming.content.client.SpellTargetMarkerRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public abstract class CombatCrosshairMixin {

	@Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
	private void youkaishomecoming$captureCombatCrosshair(GuiGraphics graphics, CallbackInfo ci) {
		if (SpellTargetMarkerRenderer.captureCrosshair(graphics)) ci.cancel();
	}
}
