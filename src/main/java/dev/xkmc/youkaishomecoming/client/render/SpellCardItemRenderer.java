package dev.xkmc.youkaishomecoming.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.xkmc.fastprojectileapi.spellcircle.SpellCircleOverlay;
import dev.xkmc.fastprojectileapi.spellcircle.SpellRenderState;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DynamicSpellItem;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellCardType;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

/**
 * 符卡自定义卡面物品渲染器 (BEWLR)。
 * 如果该符卡具有已认证的 hash 或绑定快照，则渲染带快照纹理的双面 84x128 纵向卡牌模型；
 * 否则优雅回退到原版的单色/默认模型。
 */
@OnlyIn(Dist.CLIENT)
public class SpellCardItemRenderer extends BlockEntityWithoutLevelRenderer {

	public static final SpellCardItemRenderer INSTANCE = new SpellCardItemRenderer();

	private static final ResourceLocation NON_SPELL_FRAME = typeFrame("non_spell");
	private static final ResourceLocation TIMEOUT_FRAME = typeFrame("timeout_spell");
	private static final ResourceLocation LAST_FRAME = typeFrame("last_spell");
	private static final ResourceLocation EX_FRAME = typeFrame("ex_spell");
	private static final ResourceLocation TIMEOUT_EX_FRAME = typeFrame("timeout_ex_spell");
	private static final ResourceLocation LAST_EX_FRAME = typeFrame("last_ex_spell");

	public SpellCardItemRenderer() {
		super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
	}

	private static ResourceLocation typeFrame(String name) {
		return new ResourceLocation(YoukaisHomecoming.MODID, "textures/spell_cards/frames/" + name + ".png");
	}

	@Nullable
	static ResourceLocation typeFrame(SpellCardType type, boolean ex) {
		return switch (type) {
			case NORMAL -> ex ? EX_FRAME : null;
			case NON_SPELL -> NON_SPELL_FRAME;
			case TIMEOUT_SPELL -> ex ? TIMEOUT_EX_FRAME : TIMEOUT_FRAME;
			case LAST_SPELL -> ex ? LAST_EX_FRAME : LAST_FRAME;
		};
	}

	@Override
	public void renderByItem(ItemStack stack, ItemDisplayContext transformType,
							 PoseStack poseStack, MultiBufferSource buffer,
							 int packedLight, int packedOverlay) {
		if (SpellCardMesh.isWorldItemContext(transformType)) {
			ItemStack snapshot = stack.copy();
			if (SpellCircleOverlay.deferPresentation(null, poseStack,
					(pose, buffers) -> renderCard(snapshot, transformType, pose, buffers, true, 1))) return;
		}
		renderCard(stack, transformType, poseStack, buffer, true, 1.0f);
	}

	/** Only real world actors defer; inventory/editor previews retain immediate rendering. */
	public void renderWorldPresentation(Entity entity, ItemStack stack, PoseStack pose,
			MultiBufferSource buffers, float alpha) {
		ItemStack snapshot = stack.copy();
		if (!SpellCircleOverlay.deferPresentation(entity, pose,
				(replay, target) -> renderPresentation(snapshot, replay, target, alpha)))
			renderPresentation(stack, pose, buffers, alpha);
	}

	/** Draws the existing spell-card face at the caller's world-space origin. */
	public void renderPresentation(ItemStack stack, PoseStack poseStack, MultiBufferSource buffer, float alpha) {
		renderCard(stack, ItemDisplayContext.NONE, poseStack, buffer, false, Mth.clamp(alpha, 0.0f, 1.0f));
	}

	private void renderCard(ItemStack stack, ItemDisplayContext transformType,
			PoseStack poseStack, MultiBufferSource buffer, boolean applyItemTransform, float alpha) {
		String hash = DynamicSpellItem.getCardFaceHash(stack);
		ResourceLocation textureLoc = PaintedCardTextures.get(stack);
		if (textureLoc == null) {
			textureLoc = hash.isBlank() ? SpellCardTextureCache.getLocalBySpellId(DynamicSpellItem.getSpellId(stack))
					: SpellCardTextureCache.getOrRequestCertified(hash);
		}

		// 如果无快照，正面和背面统一使用程序化生成的该 Rank 专属 84x128 东方风卡牌边框底纹，并带上单色染色
		dev.xkmc.youkaishomecoming.content.spell.analysis.SpellCardRank rank = DynamicSpellItem.getRank(stack);
		ResourceLocation defaultCardTex = dev.xkmc.youkaishomecoming.content.spell.preview.SpellCardFrameGenerator.getOrCreateDefaultCardTexture(rank);
		ResourceLocation cardTexture = textureLoc != null ? textureLoc : defaultCardTex;
		ResourceLocation frameTexture = textureLoc != null
				? dev.xkmc.youkaishomecoming.content.spell.preview.SpellCardFrameGenerator
						.getOrCreateFrameTexture(rank)
				: null;

		// 渲染 84x128 统一比例的双面卡牌
		poseStack.pushPose();

		// 视角与手持位置变换：统一采用规范的 84x128 卡牌斜持与展示变换
		if (!applyItemTransform) {
			// World presentation already supplies a centered origin and scale.
		} else if (transformType == ItemDisplayContext.GUI) {
			poseStack.translate(0.5, 0.5, 0.0);
			poseStack.scale(0.95f, 0.95f, 0.95f);
		} else if (transformType == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND) {
			poseStack.translate(0.58, 0.7, 0.35);
			poseStack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(270));
			poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-70));
			poseStack.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-50));
			poseStack.scale(0.7f, 0.7f, 0.7f);
		} else if (transformType == ItemDisplayContext.FIRST_PERSON_LEFT_HAND) {
			poseStack.translate(0.42, 0.62, 0.35);
			poseStack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(270));
			poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(80));
			poseStack.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(40));
			poseStack.scale(0.7f, 0.7f, 0.7f);
		} else if (transformType == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) {
			poseStack.translate(0.5, 0.55, 0.5);
			poseStack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(20));
			poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-85));
			poseStack.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-45));
			poseStack.scale(0.55f, 0.55f, 0.55f);
		} else if (transformType == ItemDisplayContext.THIRD_PERSON_LEFT_HAND) {
			poseStack.translate(0.5, 0.55, 0.5);
			poseStack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(20));
			poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(85));
			poseStack.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(45));
			poseStack.scale(0.55f, 0.55f, 0.55f);
		} else if (transformType == ItemDisplayContext.GROUND) {
			poseStack.translate(0.5, 0.3, 0.5);
			poseStack.scale(0.5f, 0.5f, 0.5f);
		} else if (transformType == ItemDisplayContext.FIXED) {
			poseStack.translate(0.5, 0.5, 0.5);
			poseStack.scale(0.7f, 0.7f, 0.7f);
		} else {
			poseStack.translate(0.5, 0.5, 0.5);
			poseStack.scale(0.6f, 0.6f, 0.6f);
		}

		RenderType cardRenderType = SpellRenderState.getCard(cardTexture);
		boolean foil = applyItemTransform && stack.hasFoil();
		// Independent 0..1 texture UVs need vanilla's entity-model foil path (like
		// the trident), not the atlas-sprite path used by baked item models.
		VertexConsumer cardBuilder = ItemRenderer.getFoilBufferDirect(buffer, cardRenderType, false, foil);

		// 正面（弹幕快照或默认 84x128 底纹）
		int color = (textureLoc == null) ? DynamicSpellItem.getColor(stack).argb() : 0xFFFFFFFF;
		SpellCardMesh.faces(cardBuilder, poseStack.last(), 0, color, alpha);

		if (frameTexture != null) {
			RenderType frameRenderType = SpellRenderState.getCard(frameTexture);
			VertexConsumer frameBuilder = buffer.getBuffer(frameRenderType);
			float frameOffset = 0.0005f;
			SpellCardMesh.faces(frameBuilder, poseStack.last(), frameOffset, 0xFFFFFFFF, alpha);
		}

		var typeFrame = typeFrame(DynamicSpellItem.getCardType(stack), DynamicSpellItem.isExSpell(stack));
		if (typeFrame != null) {
			var outline = buffer.getBuffer(SpellRenderState.getCard(typeFrame));
			SpellCardMesh.faces(outline, poseStack.last(), 0.001f, 0xFFFFFFFF, alpha);
		}

		poseStack.popPose();
	}
}
