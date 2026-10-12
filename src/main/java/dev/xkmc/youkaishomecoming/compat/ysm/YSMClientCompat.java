package dev.xkmc.youkaishomecoming.compat.ysm;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.xkmc.youkaishomecoming.content.entity.boss.BossYoukaiEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.GeneralYoukaiEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity;
import dev.xkmc.youkaishomecoming.content.entity.youkai.GeneralYoukaiRenderer;
import dev.xkmc.youkaishomecoming.content.entity.reimu.ReimuRenderer;
import dev.xkmc.youkaishomecoming.content.entity.fairy.CirnoRenderer;
import dev.xkmc.youkaishomecoming.content.entity.rumia.RumiaRenderer;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterRenderer;
import dev.xkmc.youkaishomecoming.init.registrate.YHEffects;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.ArrayList;
import rip.ysm.api.client.ExternalModelRenderAPI;
import rip.ysm.api.client.ExternalLivingPresentationAPI;
import rip.ysm.api.client.EntityPresentationClientAPI;
import rip.ysm.api.entity.EntityModelBindingAPI;

/** YH gameplay policy and host-renderer delegation over the public OYSM API. */
public final class YSMClientCompat {
    private static int delegatedRenderDepth;
    private static boolean registered;
    private YSMClientCompat() { }
    public static boolean isLoaded() { return YsmOpenYsmSupport.available(); }
    public static boolean isDelegatingRender() { return delegatedRenderDepth > 0; }
    public static void register() {
        if (registered || !isLoaded()) return;
        registered = true;
        EntityPresentationClientAPI.registerHostRenderer("youkaishomecoming",
                renderer -> renderer instanceof GeneralYoukaiRenderer<?> || renderer instanceof ReimuRenderer
                        || renderer instanceof CirnoRenderer || renderer instanceof RumiaRenderer
                        || renderer instanceof ShooterRenderer<?>);
        EntityPresentationClientAPI.registerProvider("youkaishomecoming", (entity, model) -> {
            if (!(entity instanceof LivingEntity living) || !(entity instanceof YsmRenderOverrideTarget)) return null;
            var value = YsmClientPresentation.resolve(living, model);
            var body = value.body();
            return new EntityPresentationClientAPI.Presentation(selectAnimation(living, model, value),
                    body == null ? "" : body.clip(), body == null ? "" : body.replayKey(),
                    value.parameters(), value.beaten());
        });
    }
    public static boolean delegateRender(LivingEntity entity, float yaw, float tick, PoseStack pose, MultiBufferSource buffer, int light) {
        if (!isLoaded() || delegatedRenderDepth > 0) return false;
        register();
        String model = entity instanceof YsmRenderOverrideTarget target ? target.getYsmModelOverride() : "";
        String texture = entity instanceof YsmRenderOverrideTarget target ? target.getYsmTextureOverride() : "";
        var binding = EntityModelBindingAPI.effective(entity);
        if (model.isBlank()) model = binding.getString("model");
        if (texture.isBlank()) texture = binding.getString("texture");
        if (model.isBlank()) return false;
        delegatedRenderDepth++;
        try {
            return ExternalModelRenderAPI.render(entity, model, texture, null, yaw, entity.getXRot(), tick, pose, buffer, light);
        } finally { delegatedRenderDepth--; }
    }
    public static List<String> loadedModelIds() { return isLoaded() ? ExternalModelRenderAPI.getLoadedModelReferences() : List.of(); }
    public static List<String> loadedTextureNames(String model) { return isLoaded() ? ExternalModelRenderAPI.getModelTextureNames(model) : List.of(); }
    public static List<String> loadedAnimationNames(String model) { return isLoaded() ? ExternalModelRenderAPI.getModelAnimationNames(model) : List.of(); }
    public static String defaultTextureName(String model) { return isLoaded() ? ExternalModelRenderAPI.getModelDefaultTextureName(model) : "default"; }
	private static String selectAnimation(LivingEntity e, String modelId, YsmPresentationResolver.Resolved presentation) {
		String mappedBeaten = presentation.beaten() && presentation.body() != null ? presentation.body().clip() + "+" : "";
		if (e instanceof YoukaiEntity youkai && youkai.isBeaten()) {
			// Route beaten poses through the special= group: the base-predicate keys
			// (defeat/falling/climbing) are only consumed when OpenYSM's base controller runs,
			// which model state machines can replace. The cap controller resolves special=
			// via resolveSpecialAnimationHint with a + fallback chain, so any model works:
			// own beaten_* animations first, then ubiquitous generic ones.
			// The prone phase also carries the sleep token: OpenYSM reads it as the external
			// virtual sleep state (ctrl.sleep / v.is_sleep / q.is_sleeping and the sleep base
			// animation). Models that rotate the body inside the clip need that state; the
			// renderer never applies a lying-down rotation on the delegated path.
			String fallback = switch (youkai.getBeatenPhase()) {
				case YoukaiEntity.BEATEN_DEFEAT -> "special=beaten_defeat+defeat+death+die+attacked";
				case YoukaiEntity.BEATEN_FALLING -> "special=beaten_falling+falling+fall+jump+fly";
				case YoukaiEntity.BEATEN_PRONE -> "special=beaten_prone+prone+climbing+climb+sleep sleep";
				default -> "special=beaten_defeat+defeat+death+die+attacked";
			};
			return "special=" + mappedBeaten + fallback.substring("special=".length());
		}
		if (e.hasEffect(YHEffects.BEATEN.get())) {
			return "special=" + mappedBeaten + "beaten_prone+prone+climbing+climb+sleep sleep";
		}
		// Isolated previews use the same signal composition without assigning effects or physical poses.
		if (presentation.beaten() && e instanceof YsmRenderOverrideTarget target) {
			return "special=" + mappedBeaten + switch (target.getYsmSignals().state()) {
				case DEFEAT -> "beaten_defeat+defeat+death+die+attacked";
				case FALLING -> "beaten_falling+falling+fall+jump+fly";
				default -> "beaten_prone+prone+climbing+climb+sleep sleep";
			};
		}
		Vec3 motion = e.getDeltaMovement();
		double horizontalSpeedSqr = motion.x * motion.x + motion.z * motion.z;
		boolean flying = e.isNoGravity();
		if (e instanceof GeneralYoukaiEntity youkai) {
			flying |= youkai.isFlying();
			if (youkai instanceof BossYoukaiEntity && youkai.isAggressive()) {
				flying = true;
			}
		}
		boolean angry = isAngryExpression(e);
		String overrideHint = YsmSpellHintClient.animationOverride(e);
		if (presentation.body() != null) {
			// Exact native clip; declared absence falls back to ordinary movement hints.
			var catalog = ExternalLivingPresentationAPI.catalog(modelId);
			if (!ExternalLivingPresentationAPI.isAvailable(catalog) || catalog.animations().contains(presentation.body().clip()))
				overrideHint = "special=" + presentation.body().clip();
		}
		String actionHint = actionAnimationHint(modelId, overrideHint);
		List<String> hints = new ArrayList<>(3);
		if (flying) {
			hints.add("fly");
		} else if (e.onGround()) {
			if (horizontalSpeedSqr > 0.0025) {
				hints.add("walk");
			} else {
				hints.add("calm");
			}
		}
		if (angry && !presentation.combatExpressionRouted() && !YsmAnimationHints.overridesPassiveExpression(overrideHint)) {
			hints.add(YSMCompatConfig.expressionToken(modelId, "angry"));
		}
		if (!actionHint.isBlank()) {
			hints.add(actionHint);
		}
		return hints.isEmpty() ? null : String.join(" ", hints);
	}

	static boolean isBeatenProjection(LivingEntity entity) {
		return entity instanceof YoukaiEntity youkai && youkai.isBeaten() || entity.hasEffect(YHEffects.BEATEN.get());
	}

	private static String actionAnimationHint(String modelId, String animation) {
		return YsmAnimationHints.normalize(animation, key -> YSMCompatConfig.expressionToken(modelId, key));
	}

	private static boolean isAngryExpression(LivingEntity entity) {
		if (entity instanceof GeneralYoukaiEntity youkai) {
			return youkai.isAggressive() ||
					youkai.getTarget() != null ||
					youkai instanceof BossYoukaiEntity boss && boss.isChaotic();
		}
		return entity.hurtTime > 0;
	}

}
