package dev.xkmc.youkaishomecoming.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;

/** Shared, full-attribute card geometry for item and deferred world presentation. */
final class SpellCardMesh {
	private static final float WIDTH = 84f / 128f * .5f, HEIGHT = .5f, THICKNESS = .005f;

	private SpellCardMesh() { }

	static boolean isWorldItemContext(ItemDisplayContext context) {
		return switch (context) {
			case THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND, GROUND, FIXED, HEAD -> true;
			default -> false;
		};
	}

	static void faces(VertexConsumer vertices, PoseStack.Pose pose, float offset, int color, float alpha) {
		int a = Math.round((color >>> 24) * alpha);
		int r = (color >>> 16) & 255, g = (color >>> 8) & 255, b = color & 255;
		quad(vertices, pose, -WIDTH, WIDTH, THICKNESS + offset, 1, r, g, b, a);
		quad(vertices, pose, WIDTH, -WIDTH, -THICKNESS - offset, -1, r, g, b, a);
	}

	private static void quad(VertexConsumer vertices, PoseStack.Pose pose, float left, float right, float z,
			float normalZ, int r, int g, int b, int a) {
		vertex(vertices, pose, left, -HEIGHT, z, 0, 1, normalZ, r, g, b, a);
		vertex(vertices, pose, right, -HEIGHT, z, 1, 1, normalZ, r, g, b, a);
		vertex(vertices, pose, right, HEIGHT, z, 1, 0, normalZ, r, g, b, a);
		vertex(vertices, pose, left, HEIGHT, z, 0, 0, normalZ, r, g, b, a);
	}

	private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, float x, float y, float z,
			float u, float v, float normalZ, int r, int g, int b, int a) {
		vertices.vertex(pose.pose(), x, y, z).color(r, g, b, a).uv(u, v)
				.overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
				.normal(pose.normal(), 0, 0, normalZ).endVertex();
	}
}
