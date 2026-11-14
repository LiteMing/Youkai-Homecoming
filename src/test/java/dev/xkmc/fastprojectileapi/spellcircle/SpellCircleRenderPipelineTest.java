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

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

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
		for (boolean rotated : new boolean[]{false, true}) {
			for (float alpha : new float[]{1.0f, 0.5f, 0.15f}) {
				verifyStroke(type, rotated, alpha, false);
				verifyStroke(type, rotated, alpha, true);
			}
		}
		System.out.println("SpellCircleRenderPipelineTest passed: " + checks + " checks (no GPU validation)");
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
