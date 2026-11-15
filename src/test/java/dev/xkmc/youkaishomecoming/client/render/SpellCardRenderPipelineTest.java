package dev.xkmc.youkaishomecoming.client.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.xkmc.fastprojectileapi.spellcircle.SpellRenderState;
import dev.xkmc.youkaishomecoming.content.spell.SpellTestBootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;

/** Production card vertices and foil batching; no game process or visual acceptance. */
public final class SpellCardRenderPipelineTest {
	private static int checks;
	private static final ResourceLocation TEXTURE = new ResourceLocation("youkaishomecoming", "card-test");

	public static void main(String[] args) throws Exception {
		if (SpellTestBootstrap.enter(SpellCardRenderPipelineTest.class, args)) return;
		SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
		RenderType card = SpellRenderState.getCard(TEXTURE);
		check(card == SpellRenderState.getCard(TEXTURE), "card material is cached");
		check(card != SpellRenderState.getSpell(TEXTURE), "card retains its own foil/depth policy");
		check(card.format() == DefaultVertexFormat.NEW_ENTITY && card.format().getVertexSize() == 36, "complete card entity format");
		check(card.outline().isEmpty(), "card does not add an outline pass");
		for (ItemDisplayContext context : ItemDisplayContext.values()) {
			boolean world = context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
					|| context == ItemDisplayContext.GROUND || context == ItemDisplayContext.FIXED || context == ItemDisplayContext.HEAD;
			check(SpellCardMesh.isWorldItemContext(context) == world, "item render-stage routing: " + context);
		}
		for (boolean rotated : new boolean[]{false, true}) {
			for (float alpha : new float[]{0, .35f, 1}) {
				vertices(card, rotated, alpha, 0, 0xCC2288DD);
				vertices(card, rotated, alpha, .0005f, 0xFFFFFFFF);
			}
		}
		foilBuffers(card);
		System.out.println("SpellCardRenderPipelineTest: " + checks + " checks passed; no in-game acceptance");
	}

	private static void vertices(RenderType card, boolean rotated, float alpha, float offset, int color) {
		PoseStack pose = new PoseStack();
		pose.translate(2, 3, 4);
		if (rotated) { pose.mulPose(Axis.YP.rotationDegrees(90)); pose.scale(2, 3, 4); }
		BufferBuilder buffer = new BufferBuilder(256);
		buffer.begin(card.mode(), card.format());
		SpellCardMesh.faces(buffer, pose.last(), offset, color, alpha);
		BufferBuilder.RenderedBuffer rendered = buffer.end();
		try {
			check(rendered.drawState().vertexCount() == 8, "front and back each retain four vertices");
			ByteBuffer data = rendered.vertexBuffer().order(ByteOrder.nativeOrder());
			float w = 84f / 128f * .5f;
			for (int i = 0; i < 8; i++) {
				int vertex = i % 4, at = i * 36;
				float direction = i < 4 ? 1 : -1;
				float x = (vertex == 0 || vertex == 3 ? -w : w) * direction;
				float y = vertex < 2 ? -.5f : .5f;
				Vector4f point = new Vector4f(x, y, (.005f + offset) * direction, 1).mul(pose.last().pose());
				near(data.getFloat(at), point.x, "transformed card X");
				near(data.getFloat(at + 4), point.y, "transformed card Y");
				near(data.getFloat(at + 8), point.z, "face/frame depth separation");
				check((data.get(at + 12) & 255) == ((color >>> 16) & 255)
						&& (data.get(at + 13) & 255) == ((color >>> 8) & 255)
						&& (data.get(at + 14) & 255) == (color & 255), "face tint or white frame preserved");
				check((data.get(at + 15) & 255) == Math.round((color >>> 24) * alpha), "fade and source opacity multiply once");
				near(data.getFloat(at + 16), vertex == 0 || vertex == 3 ? 0 : 1, "independent texture U");
				near(data.getFloat(at + 20), vertex < 2 ? 1 : 0, "independent texture V");
				check(data.getInt(at + 24) == OverlayTexture.NO_OVERLAY, "neutral packed overlay");
				check(data.getInt(at + 28) == LightTexture.FULL_BRIGHT, "full-bright packed light");
				Vector3f normal = new Vector3f(0, 0, direction).mul(pose.last().normal());
				for (int axis = 0; axis < 3; axis++) {
					int packed = (int) (Math.max(-1, Math.min(1, normal.get(axis))) * 127);
					check(Math.abs(data.get(at + 32 + axis) - packed) <= 1, "front/back transformed normal");
				}
			}
		} finally { rendered.release(); }
	}

	private static void foilBuffers(RenderType card) throws Exception {
		Class<?> type = Class.forName("dev.xkmc.fastprojectileapi.spellcircle.SpellCircleOverlay$CircleBufferSource");
		var constructor = type.getDeclaredConstructor(); constructor.setAccessible(true);
		MultiBufferSource.BufferSource buffers = (MultiBufferSource.BufferSource) constructor.newInstance();
		VertexConsumer consumer = ItemRenderer.getFoilBufferDirect(buffers, card, false, true);
		SpellCardMesh.faces(consumer, new PoseStack().last(), 0, 0xFFFFFFFF, 1);
		var builderField = MultiBufferSource.BufferSource.class.getDeclaredField("builder"); builderField.setAccessible(true);
		var fixedField = MultiBufferSource.BufferSource.class.getDeclaredField("fixedBuffers"); fixedField.setAccessible(true);
		BufferBuilder face = (BufferBuilder) builderField.get(buffers);
		BufferBuilder foil = (BufferBuilder) ((Map<?, ?>) fixedField.get(buffers)).get(RenderType.entityGlintDirect());
		check(foil != null && foil != face, "native entity foil has an independent buffer");
		var faceMesh = face.end(); var foilMesh = foil.end();
		try {
			check(faceMesh.drawState().vertexCount() == 8 && foilMesh.drawState().vertexCount() == 8,
					"foil and face both receive the full double-sided card without premature flush");
		} finally { faceMesh.release(); foilMesh.release(); }
	}

	private static void near(float actual, float expected, String label) { check(Math.abs(actual - expected) < 1e-5, label); }
	private static void check(boolean value, String label) { checks++; if (!value) throw new AssertionError(label); }
}
