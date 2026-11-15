package dev.xkmc.fastprojectileapi.spellcircle;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class SpellRenderState extends RenderType {

	private static final java.util.function.Function<ResourceLocation, RenderType> SPELL = Util.memoize(id -> create(
			"yh_spell_circle_unlit", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, false, false,
			CompositeState.builder()
					.setShaderState(new ShaderStateShard(SpellCircleShader::get))
					.setTextureState(new TextureStateShard(id, false, false))
					.setTransparencyState(TRANSLUCENT_TRANSPARENCY)
					.setDepthTestState(LEQUAL_DEPTH_TEST)
					.setWriteMaskState(COLOR_WRITE)
					.setCullState(NO_CULL)
					.createCompositeState(false)));
	private static final java.util.function.Function<ResourceLocation, RenderType> CARD = Util.memoize(id -> create(
			"yh_spell_card_unlit", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, false, false,
			CompositeState.builder()
					.setShaderState(new ShaderStateShard(SpellCircleShader::get))
					.setTextureState(new TextureStateShard(id, false, false))
					.setTransparencyState(TRANSLUCENT_TRANSPARENCY)
					.setDepthTestState(LEQUAL_DEPTH_TEST)
					// Card foil uses EQUAL depth. World cards write only the overlay's private depth.
					.setWriteMaskState(COLOR_DEPTH_WRITE)
					.setCullState(NO_CULL)
					.createCompositeState(false)));

	public static RenderType getSpell(ResourceLocation id) {
		// Unlike vanilla entityTranslucentEmissive, this shader never mixes directional light.
		// World circles run outside Oculus's world shader override; previews use it directly.
		return SPELL.apply(id);
	}

	/** Same unlit shader and blend contract, retaining the item's foil/depth requirements. */
	public static RenderType getCard(ResourceLocation id) {
		return CARD.apply(id);
	}

	private SpellRenderState(String str, Runnable a, Runnable b) {
		super(str, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, false, false, a, b);
	}

}
