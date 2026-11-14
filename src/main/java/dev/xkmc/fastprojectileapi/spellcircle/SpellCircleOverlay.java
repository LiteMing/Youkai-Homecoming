package dev.xkmc.fastprojectileapi.spellcircle;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.xkmc.fastprojectileapi.render.effect.EffectRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;


import java.util.LinkedHashMap;
import java.util.Map;

/** World-only circle pass, after shader-pack compositing but before the hand and HUD. */
public final class SpellCircleOverlay {

	private static final Map<Entity, Draw> PENDING = new LinkedHashMap<>();
	private static final SpellCircleDepthTarget DEPTH = new SpellCircleDepthTarget();
	private static final SpellCircleDepthTarget LAYER_DEPTH = new SpellCircleDepthTarget();
	private static ClientLevel level;
	private static boolean collecting;
	private static Matrix4f projection, modelView;
	private static VertexSorting sorting;
	private static MultiBufferSource.BufferSource buffer;

	private SpellCircleOverlay() {
	}

	static void beginFrame() {
		PENDING.clear();
		DEPTH.invalidate();
		LAYER_DEPTH.invalidate();
		SpellCircleShader.beginFrame();
		level = Minecraft.getInstance().level;
		collecting = level != null;
		projection = modelView = null;
	}

	static boolean defer(PoseStack pose, int light, Entity entity, float partialTick,
			@Nullable Quaternionf front) {
		if (!collecting || entity.level() != level || level.getEntity(entity.getId()) != entity) return false;
		if (projection == null) {
			projection = new Matrix4f(RenderSystem.getProjectionMatrix());
			modelView = new Matrix4f(RenderSystem.getModelViewMatrix());
			sorting = RenderSystem.getVertexSorting();
		}
		PENDING.computeIfAbsent(entity, key -> new Draw(entity, pose, light, partialTick, front));
		return true;
	}

	static void endCollection() {
		collecting = false;
	}

	static void captureDepth() {
		if (!PENDING.isEmpty()) {
			RenderTarget scene = Minecraft.getInstance().getMainRenderTarget();
			DEPTH.capture(scene);
			// Keep the fallback snapshot pristine: item/text sublayers may write depth.
			if (SpellCircleShader.wantsLayer()) LAYER_DEPTH.capture(scene);
		}
	}

	static void render() {
		if (SpellCircleShader.consumed()) { clearFrame(); return; }
		render(false);
	}

	/** Optional Oculus hook, after world shader overrides stop and before composite passes begin. */
	public static void renderShaderLayer() {
		if (SpellCircleShader.wantsLayer()) render(true);
	}

	private static void render(boolean shaderLayer) {
		collecting = false;
		Minecraft mc = Minecraft.getInstance();
		if (PENDING.isEmpty() || mc.level != level || projection == null) {
			if (!shaderLayer) clearFrame();
			return;
		}
		RenderTarget scene = mc.getMainRenderTarget();
		if (shaderLayer && !LAYER_DEPTH.matches(scene)) return;
		SpellCircleDepthTarget target = shaderLayer ? LAYER_DEPTH : DEPTH;
		try (EffectRenderState state = new EffectRenderState()) {
			try {
				if (!(shaderLayer ? target.bindLayerColor(scene) : target.bindSceneColor(scene))) {
					if (shaderLayer) return;
					scene.bindWrite(false);
				}
				state.use(projection, modelView, sorting, scene.viewWidth, scene.viewHeight);
				if (shaderLayer) {
					RenderSystem.colorMask(true, true, true, true);
					GL30.glClearBufferfv(GL11.GL_COLOR, 0, new float[]{0, 0, 0, 0});
				}
				if (buffer == null) buffer = new CircleBufferSource();
				for (Draw entry : PENDING.values()) {
					if (!entry.entity.isRemoved()) entry.render(buffer);
				}
				buffer.endBatch();
				if (shaderLayer) SpellCircleShader.publish(target.layerColor());
			} finally {
				target.detachSceneColor();
			}
		} finally {
			if (!shaderLayer) clearFrame();
		}
	}

	private static void clearFrame() {
		PENDING.clear();
		level = null;
		collecting = false;
		projection = modelView = null;
		DEPTH.invalidate();
		LAYER_DEPTH.invalidate();
		SpellCircleShader.invalidate();
	}

	static void close() {
		clearFrame();
		DEPTH.close();
		LAYER_DEPTH.close();
	}

	/** Avoid Oculus's world-entity factory batching in this already-composited pass. */
	private static final class CircleBufferSource extends MultiBufferSource.BufferSource {
		private CircleBufferSource() {
			super(new BufferBuilder(256), Map.of());
		}
	}

	static final class Draw {
		final Entity entity;
		final Matrix4f pose;
		final Matrix3f normal;
		final int light;
		final float partialTick;
		@Nullable final Quaternionf front;

		Draw(Entity entity, PoseStack stack, int light, float partialTick, @Nullable Quaternionf front) {
			this.entity = entity;
			this.pose = new Matrix4f(stack.last().pose());
			this.normal = new Matrix3f(stack.last().normal());
			this.light = light;
			this.partialTick = partialTick;
			this.front = front == null ? null : new Quaternionf(front);
		}

		void render(MultiBufferSource buffer) {
			PoseStack stack = new PoseStack();
			stack.last().pose().set(pose);
			stack.last().normal().set(normal);
			SpellCircleLayer.renderImpl(stack, buffer, light, entity, partialTick, front);
		}
	}
}
