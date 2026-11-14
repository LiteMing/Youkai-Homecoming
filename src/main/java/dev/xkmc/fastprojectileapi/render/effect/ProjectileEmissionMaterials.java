package dev.xkmc.fastprojectileapi.render.effect;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.xkmc.fastprojectileapi.render.core.DisplayType;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;

/** Exact depth/blend profiles of the native YH materials, with unlit linear emission shaders. */
public abstract class ProjectileEmissionMaterials extends RenderType {

	private static final Map<RenderType, Material> MATERIALS = new IdentityHashMap<>();

	private ProjectileEmissionMaterials() { super("unused", DefaultVertexFormat.POSITION_COLOR,
			VertexFormat.Mode.QUADS, 256, false, false, () -> { }, () -> { }); }

	public static RenderType track(RenderType original, @Nullable ResourceLocation texture, DisplayType display,
			boolean cull, boolean depthWrite, boolean depthOnly, boolean core) {
		MATERIALS.put(original, new Material(texture, display, cull, depthWrite, depthOnly, core));
		return original;
	}

	static Material material(RenderType original) {
		Material material = MATERIALS.get(original);
		if (material == null) throw new IllegalArgumentException("Unregistered YH projectile material");
		return material;
	}

	static final class Material {
		final boolean core;
		final ResourceLocation texture;
		final DisplayType display;
		final boolean cull, depthWrite, depthOnly;
		private RenderType emission;

		Material(ResourceLocation texture, DisplayType display, boolean cull, boolean depthWrite,
				boolean depthOnly, boolean core) {
			this.texture = texture; this.display = display; this.cull = cull;
			this.depthWrite = depthWrite; this.depthOnly = depthOnly; this.core = core;
		}

		RenderType renderType() {
			if (emission != null) return emission;
			var state = CompositeState.builder()
					.setShaderState(new ShaderStateShard(() -> ProjectileEmissionShaders.get(texture != null, display)))
					.setTransparencyState(switch (display) {
						case SOLID -> NO_TRANSPARENCY;
						case TRANSPARENT -> TRANSLUCENT_TRANSPARENCY;
						case ADDITIVE -> ADDITIVE_TRANSPARENCY;
					})
					.setWriteMaskState(depthOnly ? DEPTH_WRITE : depthWrite ? COLOR_DEPTH_WRITE : COLOR_WRITE)
					.setDepthTestState(LEQUAL_DEPTH_TEST).setCullState(cull ? CULL : NO_CULL);
			if (texture != null) state.setTextureState(new TextureStateShard(texture, false, false));
			return emission = create("yh_projectile_emission", texture == null
					? DefaultVertexFormat.POSITION_COLOR : DefaultVertexFormat.POSITION_TEX_COLOR,
					VertexFormat.Mode.QUADS, 256, false, false, state.createCompositeState(false));
		}
	}
}
