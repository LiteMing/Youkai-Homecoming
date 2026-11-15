package dev.xkmc.youkaishomecoming.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.xkmc.fastprojectileapi.spellcircle.SpellCircleLayer;
import dev.xkmc.youkaishomecoming.content.entity.youkai.SpellCertificationEntity;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;

/** Card and circle share the target's interpolated position and outline buffer. */
public final class SpellCertificationRenderer extends EntityRenderer<SpellCertificationEntity> {

	public SpellCertificationRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	public void render(SpellCertificationEntity entity, float yaw, float partialTick,
			PoseStack pose, MultiBufferSource buffer, int light) {
		SpellCircleLayer.renderImpl(pose, buffer, light, entity, partialTick,
				entityRenderDispatcher.cameraOrientation());
		if (entity.displayCard().isEmpty()) return;
		pose.pushPose();
		pose.translate(0, entity.getBbHeight() / 2, 0);
		pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
		pose.scale(0.6f, 0.6f, 0.6f);
		SpellCardItemRenderer.INSTANCE.renderWorldPresentation(entity, entity.displayCard(), pose, buffer, 1);
		pose.popPose();
	}

	@Override
	public ResourceLocation getTextureLocation(SpellCertificationEntity entity) {
		return YoukaisHomecoming.loc("textures/entities/spell_circle.png");
	}
}
