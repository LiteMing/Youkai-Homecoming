package dev.xkmc.youkaishomecoming.compat.stg.control;

import dev.xkmc.fastprojectileapi.render.virtual.ClientDanmakuCache;
import dev.xkmc.fastprojectileapi.spellcircle.SpellCircleOverlay;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Collect focus lines alongside circles; draw only after world shader compositing. */
@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = YoukaisHomecoming.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClassicControlHitboxRenderer {

	private ClassicControlHitboxRenderer() {
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void render(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES
				|| !ClassicControlClient.shouldRenderFocusHitbox()) return;
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null) return;
		var player = minecraft.player;
		var camera = event.getCamera();
		if (!camera.isDetached() && camera.getEntity() == player) return;
		Vec3 cameraPos = camera.getPosition();
		float partialTick = event.getPartialTick();
		SpellCircleOverlay.deferOverlay(player, event.getPoseStack(), (pose, buffers) -> {
			var hitboxType = ClientDanmakuCache.danmakuHitboxRenderType();
			ClientDanmakuCache.renderPlayerDanmakuHitbox(pose, buffers.getBuffer(hitboxType),
					player, cameraPos.x, cameraPos.y, cameraPos.z, partialTick);
			ClientDanmakuCache.endHitboxBatch(buffers);
		});
	}
}
