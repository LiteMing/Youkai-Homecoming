package dev.xkmc.youkaishomecoming.compat.exposure;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import io.github.mortuusars.exposure.Exposure;
import io.github.mortuusars.exposure.ExposureClient;
import io.github.mortuusars.exposure.camera.capture.CapturedFramesHistory;
import io.github.mortuusars.exposure.render.PhotographRenderer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.List;

@OnlyIn(Dist.CLIENT)
final class ExposureThumbnail {
	static int size() {
		return ExposureClient.getExposureRenderer().getSize();
	}

	static void render(GuiGraphics graphics, int x, int y, float scale, int alpha) {
		List<CompoundTag> frames = CapturedFramesHistory.get();
		if (frames.isEmpty()) return;

		// Get the most recent frame
		CompoundTag latestFrame = frames.get(0);

		// Create a photograph ItemStack with the frame data
		ItemStack photoStack = new ItemStack(Exposure.Items.PHOTOGRAPH.get());
		photoStack.setTag(latestFrame.copy());

		PoseStack pose = graphics.pose();
		pose.pushPose();
		pose.translate(x, y, 100); // Z offset to render above background
		pose.scale(scale, scale, scale);

		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();

		MultiBufferSource.BufferSource bufferSource = MultiBufferSource.immediate(Tesselator.getInstance().getBuilder());
		PhotographRenderer.render(photoStack, false, false, pose, bufferSource,
				LightTexture.FULL_BRIGHT, 255, 255, 255, alpha);
		bufferSource.endBatch();

		pose.popPose();
	}
}
