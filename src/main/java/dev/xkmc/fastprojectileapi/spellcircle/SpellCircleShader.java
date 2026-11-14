package dev.xkmc.fastprojectileapi.spellcircle;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import dev.xkmc.fastprojectileapi.render.effect.EffectTexture;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;

@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = "youkaishomecoming", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SpellCircleShader {

	static final ResourceLocation LAYER = new ResourceLocation("youkaishomecoming", "textures/effect/spell_circle_overlay");
	private static ShaderInstance shader;
	private static LayerTexture texture;

	private SpellCircleShader() { }

	static ShaderInstance get() { return shader; }

	@SubscribeEvent
	public static void register(RegisterShadersEvent event) throws IOException {
		event.registerShader(new ShaderInstance(event.getResourceProvider(),
				new ResourceLocation("youkaishomecoming", "spell_circle_unlit"), DefaultVertexFormat.NEW_ENTITY), value -> shader = value);
		SpellCircleOverlay.close();
		texture = new LayerTexture();
		Minecraft.getInstance().getTextureManager().register(LAYER, texture);
	}

	static void beginFrame() { if (texture != null) texture.beginFrame(); }
	static boolean wantsLayer() { return texture != null && texture.wantsLayer(); }
	static void publish(int id) { if (texture != null) texture.publish(id); }
	static boolean consumed() { return texture != null && texture.consumed(); }
	static void invalidate() { if (texture != null) texture.publish(-1); }

	static final class LayerTexture extends EffectTexture {
		LayerTexture() { super(() -> YHModConfig.CLIENT.shaderEmissionCompatibility.get()); }
	}
}
