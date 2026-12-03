package dev.xkmc.fastprojectileapi.spellcircle;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import dev.xkmc.youkaishomecoming.content.spell.SpellTestBootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

/** CPU-side render contract checks; does not create a window or validate shader output. */
public final class SpellCircleRenderPipelineTest {

	private static int checks;

	public static void main(String[] args) throws Exception {
		if (SpellTestBootstrap.enter(SpellCircleRenderPipelineTest.class, args)) return;
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		ResourceLocation texture = new ResourceLocation("youkaishomecoming", "textures/entities/spell_circle.png");
		RenderType type = SpellRenderState.getSpell(texture);
		check(type != RenderType.entityTranslucentEmissive(texture, false), "dedicated unlit circle material");
		check(type == SpellRenderState.getSpell(texture), "shared cached render type");
		check(type.format() == DefaultVertexFormat.NEW_ENTITY, "complete entity vertex format");
		check(type.mode() == VertexFormat.Mode.QUADS, "quad geometry");
		check(type.outline().isEmpty(), "no added outline pass");
		check(type.format().getVertexSize() == 36, "expected entity attribute offsets");
		verifyRecursiveComponentGuard(type);
		verifyColorModes(type);
		for (boolean rotated : new boolean[]{false, true}) {
			for (float alpha : new float[]{1.0f, 0.5f, 0.15f}) {
				verifyStroke(type, rotated, alpha, false);
				verifyStroke(type, rotated, alpha, true);
			}
		}
		System.out.println("SpellCircleRenderPipelineTest passed: " + checks + " checks (no GPU validation)");
	}

	private static void verifyColorModes(RenderType type) {
		BufferBuilder gradientBuffer = new BufferBuilder(256);
		gradientBuffer.begin(type.mode(), type.format());
		SpellComponent.RenderHandle gradientHandle = new SpellComponent.RenderHandle(
				new PoseStack(), ignored -> gradientBuffer, type, 0, 0);
		SpellComponent.Stroke gradient = new SpellComponent.Stroke();
		gradient.vertex = 4;
		gradient.cycle = 1;
		gradient.radius = 16;
		gradient.width = 2;
		gradient.color = "#FF0000";
		gradient.color_mode = "gradient";
		gradient.color_palette.add("#FF0000");
		gradient.color_palette.add("#0000FF");
		gradient.render(gradientHandle);
		BufferBuilder.RenderedBuffer gradientVertices = gradientBuffer.end();
		try {
			ByteBuffer data = gradientVertices.vertexBuffer().order(ByteOrder.nativeOrder());
			check(packedColor(data, 0) == 0xFFFF0000, "gradient begins at its first palette color");
			check(packedColor(data, 2) == 0xFFBF003F, "gradient interpolates between stroke segments");
			check(packedColor(data, 14) == 0xFF0000FF, "gradient ends at its last palette color");
		} finally {
			gradientVertices.release();
		}

		BufferBuilder cycleBuffer = new BufferBuilder(256);
		cycleBuffer.begin(type.mode(), type.format());
		SpellComponent.RenderHandle cycleHandle = new SpellComponent.RenderHandle(
				new PoseStack(), ignored -> cycleBuffer, type, 5, 0);
		SpellComponent.Stroke cycle = new SpellComponent.Stroke();
		cycle.vertex = 4;
		cycle.cycle = 1;
		cycle.radius = 16;
		cycle.width = 2;
		cycle.color = "#FF0000";
		cycle.color_mode = "cycle";
		cycle.color_interval = 5;
		cycle.color_palette.add("#FF0000");
		cycle.color_palette.add("#0000FF");
		cycle.render(cycleHandle);
		BufferBuilder.RenderedBuffer cycleVertices = cycleBuffer.end();
		try {
			ByteBuffer data = cycleVertices.vertexBuffer().order(ByteOrder.nativeOrder());
			check(packedColor(data, 0) == 0xFF0000FF && packedColor(data, 15) == 0xFF0000FF,
					"cycle selects a uniform palette color by tick interval");
		} finally {
			cycleVertices.release();
		}
	}

	private static int packedColor(ByteBuffer data, int vertex) {
		int offset = vertex * 36 + 12;
		return (data.get(offset + 3) & 255) << 24
				| (data.get(offset) & 255) << 16
				| (data.get(offset + 1) & 255) << 8
				| data.get(offset + 2) & 255;
	}

	private static void verifyRecursiveComponentGuard(RenderType type) throws ReflectiveOperationException {
		PoseStack pose = new PoseStack();
		SpellComponent.RenderHandle handle = new SpellComponent.RenderHandle(pose, ignored -> null, type, 0, 0);
		RenderProbe self = new RenderProbe();
		link(self, self);
		PoseStack.Pose initialPose = pose.last();
		self.render(handle);
		check(self.renderCalls == 2, "cyclic child is stopped at its back-edge");
		check(pose.last() == initialPose, "cyclic render restores the pose stack");
		check(handle.beginComponentRender(self), "component leaves the render path after a cycle");
		handle.endComponentRender(self);

		RenderProbe[] chain = new RenderProbe[66];
		for (int i = 0; i < chain.length; i++) {
			chain[i] = new RenderProbe();
			if (i > 0) link(chain[i - 1], chain[i]);
		}
		chain[0].render(handle);
		check(chain[64].renderCalls == 1 && chain[65].renderCalls == 0,
				"component recursion stops at the 64-level limit");
		check(handle.beginComponentRender(chain[0]), "component leaves the render path after depth limit");
		handle.endComponentRender(chain[0]);
	}

	private static void link(SpellComponent parent, SpellComponent child) throws ReflectiveOperationException {
		SpellComponent.Layer layer = new SpellComponent.Layer();
		layer.children.add("test:child");
		Field children = SpellComponent.Layer.class.getDeclaredField("_children");
		children.setAccessible(true);
		children.set(layer, List.of(child));
		parent.layers.add(layer);
	}

	private static final class RenderProbe extends SpellComponent {
		private int renderCalls;

		@Override
		public void render(RenderHandle handle) {
			renderCalls++;
			super.render(handle);
		}
	}

	private static void verifyStroke(RenderType type, boolean rotated, float alpha, boolean progress) {
		BufferBuilder buffer = new BufferBuilder(256);
		buffer.begin(type.mode(), type.format());
		PoseStack pose = new PoseStack();
		if (rotated) pose.mulPose(Axis.YP.rotationDegrees(90));
		int light = 0x00A00050;
		SpellComponent.RenderHandle handle = new SpellComponent.RenderHandle(pose, ignored -> buffer, type, 0, light);
		handle.alpha = alpha;
		SpellComponent.Stroke stroke = new SpellComponent.Stroke();
		stroke.vertex = 8;
		stroke.cycle = progress ? -1 : 1;
		stroke.radius = 16;
		stroke.width = 2;
		stroke.z = 0.05f;
		stroke.color = "0xFF40A0F0";
		if (progress) stroke.renderProgressRange(handle, 0.25f, 0.75f);
		else stroke.render(handle);
		BufferBuilder.RenderedBuffer rendered = buffer.end();
		try {
			int count = progress ? 16 : 32;
			check(rendered.drawState().vertexCount() == count, "stroke/progress quad count");
			ByteBuffer data = rendered.vertexBuffer().order(ByteOrder.nativeOrder());
			for (int i = 0; i < count; i++) {
				int offset = i * 36;
				check(Float.isFinite(data.getFloat(offset)) && Float.isFinite(data.getFloat(offset + 4))
						&& Float.isFinite(data.getFloat(offset + 8)), "finite transformed position");
				check((data.get(offset + 12) & 255) == 0x40 && (data.get(offset + 13) & 255) == 0xA0
						&& (data.get(offset + 14) & 255) == 0xF0, "stroke color");
				check((data.get(offset + 15) & 255) == (int) (255 * alpha), "life/parent alpha preserved");
				check(Float.isFinite(data.getFloat(offset + 16)) && Float.isFinite(data.getFloat(offset + 20)), "texture UV");
				check((data.getShort(offset + 24) & 65535) == (OverlayTexture.NO_OVERLAY & 65535)
						&& (data.getShort(offset + 26) & 65535) == (OverlayTexture.NO_OVERLAY >>> 16), "neutral overlay");
				check((data.getShort(offset + 28) & 65535) == (light & 65535)
						&& (data.getShort(offset + 30) & 65535) == (light >>> 16), "packed light");
				check(Math.abs(data.get(offset + 32) - (rotated ? 127 : 0)) <= 1
						&& data.get(offset + 33) == 0
						&& Math.abs(data.get(offset + 34) - (rotated ? 0 : 127)) <= 1, "billboard-transformed normal");
			}
		} finally {
			rendered.release();
		}
	}

	private static void check(boolean condition, String description) {
		checks++;
		if (!condition) throw new AssertionError(description);
	}
}
