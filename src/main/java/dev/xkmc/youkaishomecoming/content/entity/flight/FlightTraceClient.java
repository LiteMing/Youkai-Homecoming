package dev.xkmc.youkaishomecoming.content.entity.flight;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.xkmc.fastprojectileapi.render.virtual.ClientDanmakuCache;
import dev.xkmc.fastprojectileapi.spellcircle.SpellCircleOverlay;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Mod.EventBusSubscriber(value = Dist.CLIENT, modid = YoukaisHomecoming.MODID)
public final class FlightTraceClient {
	private record Frame(ClientLevel level, long expires, List<FlightTraceToClient.Stroke> strokes) { }
	private static final Map<Integer, Frame> frames = new HashMap<>();

	static void accept(int entity, List<FlightTraceToClient.Stroke> strokes) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null || strokes.isEmpty()) frames.remove(entity);
		else frames.put(entity, new Frame(level, level.getGameTime() + 12, strokes));
	}

	@SubscribeEvent
	public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { frames.clear(); }

	@SubscribeEvent
	public static void render(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || frames.isEmpty()) return;
		var level = Minecraft.getInstance().level;
		frames.values().removeIf(frame -> frame.level != level || level.getGameTime() >= frame.expires);
		Vec3 camera = event.getCamera().getPosition();
		frames.forEach((id, frame) -> {
			var actor = level.getEntity(id);
			if (actor == null) return;
			SpellCircleOverlay.deferOverlay(actor, event.getPoseStack(), (stack, buffers) -> {
				var vertices = buffers.getBuffer(ClientDanmakuCache.danmakuHitboxRenderType());
				for (var stroke : frame.strokes) {
					Vec3 previous = null;
					for (Vec3 world : stroke.points()) {
						Vec3 point = world.subtract(camera);
						if (stroke.markers()) {
							line(stack.last(), vertices, point.add(-.4,0,0), point.add(.4,0,0), stroke.color());
							line(stack.last(), vertices, point.add(0,-.4,0), point.add(0,.4,0), stroke.color());
							line(stack.last(), vertices, point.add(0,0,-.4), point.add(0,0,.4), stroke.color());
						} else if (previous != null) line(stack.last(), vertices, previous, point, stroke.color());
						previous = point;
					}
				}
				ClientDanmakuCache.endHitboxBatch(buffers);
			});
		});
	}

	private static void line(PoseStack.Pose pose, VertexConsumer vertices, Vec3 a, Vec3 b, int color) {
		Vec3 n = b.subtract(a).normalize();
		if (n.lengthSqr() == 0) return;
		vertex(pose, vertices, a, n, color);
		vertex(pose, vertices, b, n, color);
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer vertices, Vec3 point, Vec3 n, int color) {
		vertices.vertex(pose.pose(), (float) point.x, (float) point.y, (float) point.z)
				.color(color >> 16 & 255, color >> 8 & 255, color & 255, 255)
				.normal(pose.normal(), (float)n.x, (float)n.y, (float)n.z).endVertex();
	}
}
