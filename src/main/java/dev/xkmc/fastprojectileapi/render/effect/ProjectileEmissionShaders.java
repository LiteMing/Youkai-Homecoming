package dev.xkmc.fastprojectileapi.render.effect;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.xkmc.fastprojectileapi.render.core.DisplayType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;

@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = "youkaishomecoming", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ProjectileEmissionShaders {

	private static final ShaderInstance[][] PROGRAMS = new ShaderInstance[2][DisplayType.values().length];

	private ProjectileEmissionShaders() { }

	static ShaderInstance get(boolean textured, DisplayType display) {
		return PROGRAMS[textured ? 1 : 0][display.ordinal()];
	}

	@SubscribeEvent
	public static void register(RegisterShadersEvent event) throws IOException {
		for (boolean textured : new boolean[]{false, true}) {
			for (DisplayType display : DisplayType.values()) {
				ResourceLocation id = new ResourceLocation("youkaishomecoming", "projectile_emission_"
						+ (textured ? "textured_" : "color_") + display.getName());
				event.registerShader(new ShaderInstance(event.getResourceProvider(), id,
						textured ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR),
						shader -> PROGRAMS[textured ? 1 : 0][display.ordinal()] = shader);
			}
		}
		ProjectileEmission.reload();
	}
}
