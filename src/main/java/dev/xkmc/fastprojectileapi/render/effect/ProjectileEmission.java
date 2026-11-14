package dev.xkmc.fastprojectileapi.render.effect;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.xkmc.fastprojectileapi.render.type.RenderableProjectileType;
import dev.xkmc.l2serial.util.Wrappers;
import dev.xkmc.youkaishomecoming.init.data.YHModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

/** Supplemental emission only; native projectile body draws and scene depth remain untouched. */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = "youkaishomecoming", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ProjectileEmission {

	public static final ResourceLocation TEXTURE = new ResourceLocation("youkaishomecoming", "textures/effect/projectile_emission");
	private static final List<Stage> STAGES = new ArrayList<>();
	private static EffectTexture texture;
	private static ClientLevel level;
	private static int count;
	private static EmissionBuffers buffers;

	private ProjectileEmission() { }

	static void reload() {
		close(); texture = new EffectTexture(() -> YHModConfig.CLIENT.shaderEmissionCompatibility.get());
		Minecraft.getInstance().getTextureManager().register(TEXTURE, texture);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void begin(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
		clearFrame(); level = Minecraft.getInstance().level;
		if (texture != null) texture.beginFrame();
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void end(RenderLevelStageEvent event) {
		if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) clearFrame();
	}

	@SubscribeEvent
	public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { close(); }

	public static boolean collecting() {
		return texture != null && texture.wantsLayer() && level != null && Minecraft.getInstance().level == level;
	}

	/** Called immediately before the original world queue flush; the lists are detached by that flush. */
	public static void capture(List<Draw> draws) {
		if (!collecting() || draws.isEmpty()) return;
		if (count == STAGES.size()) STAGES.add(new Stage());
		Stage stage = STAGES.get(count);
		if (!stage.target.capture(Minecraft.getInstance().getMainRenderTarget())) return;
		stage.draws = draws;
		stage.projection = new Matrix4f(RenderSystem.getProjectionMatrix());
		stage.modelView = new Matrix4f(RenderSystem.getModelViewMatrix());
		stage.sorting = RenderSystem.getVertexSorting();
		count++;
	}

	/** Optional Oculus hook, after world shader overrides stop and before shader-pack compositing. */
	public static void renderShaderLayer() {
		if (!collecting() || count == 0) return;
		RenderTarget scene = Minecraft.getInstance().getMainRenderTarget();
		for (int i = 0; i < count; i++) if (!STAGES.get(i).target.matches(scene)) return;
		try (EffectRenderState state = new EffectRenderState()) {
			Stage first = STAGES.get(0);
			try {
				if (!first.target.bindLayerColor(scene)) return;
				state.use(first.projection, first.modelView, first.sorting, scene.viewWidth, scene.viewHeight);
				RenderSystem.colorMask(true, true, true, true);
				GL30.glClearBufferfv(GL11.GL_COLOR, 0, new float[]{0, 0, 0, 0});
			} finally { first.target.detachSceneColor(); }
			int color = first.target.layerColor();
			if (buffers == null) buffers = new EmissionBuffers();
			for (int i = 0; i < count; i++) {
				Stage stage = STAGES.get(i);
				try {
					if (!stage.target.bindColor(scene, color)) return;
					state.use(stage.projection, stage.modelView, stage.sorting, scene.viewWidth, scene.viewHeight);
					for (Draw draw : stage.draws) if (draw.type.hasDepthPrepass()) draw.depth(buffers);
					buffers.endBatch();
					for (Draw draw : stage.draws) draw.color(buffers);
					buffers.endBatch();
				} finally { stage.target.detachSceneColor(); }
			}
			GlStateManager._bindTexture(color);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
			GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
			texture.publish(color);
		}
	}

	private static void clearFrame() {
		for (Stage stage : STAGES) { stage.draws = List.of(); stage.target.invalidate(); }
		count = 0; level = null;
		if (texture != null) texture.invalidate();
	}

	private static void close() {
		clearFrame();
		for (Stage stage : STAGES) stage.target.close();
		STAGES.clear();
	}

	public record Draw(RenderableProjectileType<?, ?> type, List<?> instances) {
		void depth(MultiBufferSource buffer) { type.startDepth(buffer, Wrappers.cast(instances)); }
		void color(MultiBufferSource buffer) { type.start(buffer, Wrappers.cast(instances)); }
	}

	private static final class Stage {
		final EffectRenderTarget target = new EffectRenderTarget();
		List<Draw> draws = List.of();
		Matrix4f projection, modelView;
		VertexSorting sorting;
	}

	/** Mirrors Oculus's core-after-shell DECAL order without routing private-FBO draws into its batches. */
	static final class EmissionBuffers implements MultiBufferSource {
		private final Map<RenderType, BufferBuilder> coreBuilders = new LinkedHashMap<>();
		private final DirectBuffers ordinary = new DirectBuffers(Map.of()), cores = new DirectBuffers(coreBuilders);

		@Override
		public VertexConsumer getBuffer(RenderType original) {
			var material = ProjectileEmissionMaterials.material(original);
			RenderType emission = material.renderType();
			if (material.core) coreBuilders.computeIfAbsent(emission, key -> new BufferBuilder(256));
			return (material.core ? cores : ordinary).getBuffer(emission);
		}

		void endBatch() { ordinary.endBatch(); cores.endBatch(); }
	}

	private static final class DirectBuffers extends MultiBufferSource.BufferSource {
		DirectBuffers(Map<RenderType, BufferBuilder> fixed) { super(new BufferBuilder(256), fixed); }
	}
}
