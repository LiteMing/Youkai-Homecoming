package dev.xkmc.youkaishomecoming.mixin.client;

import dev.xkmc.fastprojectileapi.spellcircle.SpellCircleOverlay;
import dev.xkmc.fastprojectileapi.render.effect.ProjectileEmission;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Soft hook: no Oculus classes are linked, and unsupported versions retain the final overlay. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.IrisRenderingPipeline", remap = false)
public abstract class OculusSpellCircleCompositeMixin {

	@Inject(method = "finalizeLevelRendering", at = @At(value = "INVOKE",
			target = "Lnet/irisshaders/iris/pipeline/CompositeRenderer;renderAll()V"), require = 0)
	private void youkaishomecoming$exportSpellCircles(CallbackInfo ci) {
		ProjectileEmission.renderShaderLayer();
		SpellCircleOverlay.renderShaderLayer();
	}
}
