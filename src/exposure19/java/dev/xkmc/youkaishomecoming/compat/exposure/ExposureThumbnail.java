package dev.xkmc.youkaishomecoming.compat.exposure;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import io.github.mortuusars.exposure.Exposure.DataComponents;
import io.github.mortuusars.exposure.Exposure.Items;
import io.github.mortuusars.exposure.ExposureClient;
import io.github.mortuusars.exposure.client.render.photograph.PhotographRenderer;
import io.github.mortuusars.exposure.world.camera.frame.Frame;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
final class ExposureThumbnail {
	private static Frame lastFrame = Frame.EMPTY;
	private static final int PHOTO_SIZE = 256;

	static void setFrame(CompoundTag tag) {
		lastFrame = Frame.CODEC.parse(NbtOps.INSTANCE, tag).result().orElse(Frame.EMPTY);
	}

	static int size() {
		return PHOTO_SIZE;
	}

	static void render(GuiGraphics graphics, int x, int y, float scale, int alpha) {
		if (lastFrame.equals(Frame.EMPTY)) return;

		// Create a photograph ItemStack with the frame data
		ItemStack photoStack = new ItemStack(Items.PHOTOGRAPH.get());
		DataComponents.setPhotographFrame(photoStack, lastFrame);

		PoseStack pose = graphics.pose();
		pose.pushPose();
		pose.translate(x, y, 100); // Z offset to render above background
		float renderScale = PHOTO_SIZE * scale;
		pose.scale(renderScale, renderScale, renderScale);

		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();

		MultiBufferSource.BufferSource bufferSource = MultiBufferSource.immediate(Tesselator.getInstance().getBuilder());
		PhotographRenderer renderer = ExposureClient.photographRenderer();
		renderer.render(photoStack, false, false, pose, bufferSource,
				LightTexture.FULL_BRIGHT, 255, 255, 255, alpha);
		bufferSource.endBatch();

		pose.popPose();
	}
}
