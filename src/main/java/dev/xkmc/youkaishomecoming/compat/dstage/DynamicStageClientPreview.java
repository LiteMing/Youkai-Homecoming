package dev.xkmc.youkaishomecoming.compat.dstage;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.xkmc.fastprojectileapi.render.core.ProjectileRenderHelper;
import dev.xkmc.youkaishomecoming.content.spell.definition.SpellDefinition;
import dev.xkmc.youkaishomecoming.content.spell.game.StageWaveSpells;
import dev.xkmc.youkaishomecoming.content.spell.preview.PreviewCardHolder;
import dev.xkmc.youkaishomecoming.content.spell.preview.VirtualSpellScene;
import dev.xkmc.youkaishomecoming.content.spell.runtime.SpellRegistry;
import dev.xkmc.youkaishomecoming.content.spell.shooter.ShooterEntity;
import dev.xkmc.youkaishomecoming.init.YoukaisHomecoming;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Optional client-only preview provider registered with Dynamic Stage's {@code StageDirectorPreviewSpi}.
 *
 * <p>Simulates {@code yh:wave_spell} cues purely in memory via {@link VirtualSpellScene} with:
 * <ul>
 *   <li>Bounded LRU cache (&le; 12 scenes) + level-change/clear YSM cleanup (zero leaks).</li>
 *   <li>Disabled preview target collisions &amp; zeroed target velocity (never touches Spell Editor prefs).</li>
 *   <li>Pre-baked 3D Shooter trajectory polylines + time-budgeted (&le; 3.5ms/frame) timeline scrub.</li>
 *   <li>Clean in-world Shooter &amp; Danmaku/Laser rendering flushed immediately via {@link ProjectileRenderHelper}.</li>
 * </ul></p>
 */
@OnlyIn(Dist.CLIENT)
public final class DynamicStageClientPreview {

	private static final int MAX_CACHED_SCENES = 12;
	private static final int MAX_PREVIEW_WINDOW_TICKS = 260;
	private static final int TRAJECTORY_BAKE_TICKS = 140;
	private static final long FRAME_SIM_BUDGET_NANOS = 3_500_000L; // 3.5 ms per frame cap

	private static boolean initialized;
	@Nullable private static Method frameDisplayTick;
	@Nullable private static Method frameSelectedEventId;
	@Nullable private static Method frameCues;
	@Nullable private static Method cueEventId;
	@Nullable private static Method cueAtTick;
	@Nullable private static Method cueWorldPos;
	@Nullable private static Method cueYaw;
	@Nullable private static Method cuePitch;
	@Nullable private static Method cueCueId;
	@Nullable private static Method cuePayloadJson;

	private static WeakReference<Level> cachedLevel = new WeakReference<>(null);
	private static final LinkedHashMap<SceneKey, CachedWave> CACHE = new LinkedHashMap<>(16, 0.75f, true);

	private DynamicStageClientPreview() {
	}

	public static synchronized void initClient() {
		if (initialized) {
			return;
		}
		try {
			Class<?> spiClass = Class.forName("vibe.liteming.dynamicstage.client.director.StageDirectorPreviewSpi");
			Class<?> providerClass = Class.forName("vibe.liteming.dynamicstage.client.director.StageDirectorPreviewSpi$Provider");
			Class<?> frameClass = Class.forName("vibe.liteming.dynamicstage.client.director.StageDirectorPreviewSpi$PreviewFrame");
			Class<?> cueClass = Class.forName("vibe.liteming.dynamicstage.client.director.StageDirectorPreviewSpi$CuePoint");

			frameDisplayTick = frameClass.getMethod("displayTick");
			frameSelectedEventId = frameClass.getMethod("selectedEventId");
			frameCues = frameClass.getMethod("cues");

			cueEventId = cueClass.getMethod("eventId");
			cueAtTick = cueClass.getMethod("atTick");
			cueWorldPos = cueClass.getMethod("worldPos");
			cueYaw = cueClass.getMethod("yaw");
			cuePitch = cueClass.getMethod("pitch");
			cueCueId = cueClass.getMethod("cueId");
			cuePayloadJson = cueClass.getMethod("payloadJson");

			// Register quick-add YH Shooter wave presets into Dynamic Stage Studio UI
			Method registerPreset = spiClass.getMethod("registerCuePreset",
					String.class, String.class, String.class, String.class, String.class);
			registerPreset.invoke(null, "wing", "YH翼阵波次", "yh:wave_spell",
					"{\"spell\":\"" + StageWaveSpells.WING_FAN + "\",\"duration\":45}", "mob");
			registerPreset.invoke(null, "ring", "YH环幕妖精", "yh:wave_spell",
					"{\"spell\":\"" + StageWaveSpells.RING_BLOOM + "\",\"duration\":12}", "mob");
			registerPreset.invoke(null, "boss", "YH道中炮台", "yh:wave_spell",
					"{\"spell\":\"" + StageWaveSpells.MIDBOSS_TURRET + "\",\"duration\":12}", "objective");

			// Register dynamic Proxy implementing StageDirectorPreviewSpi.Provider
			InvocationHandler handler = (proxy, method, args) -> {
				String name = method.getName();
				if ("equals".equals(name)) return proxy == args[0];
				if ("hashCode".equals(name)) return System.identityHashCode(proxy);
				if ("toString".equals(name)) return "YoukaiHomecomingStagePreviewProvider";
				if ("render".equals(name) && args != null && args.length == 4) {
					renderFrame((PoseStack) args[0], (Camera) args[1], (float) args[2], args[3]);
					return null;
				}
				if ("clear".equals(name)) {
					clearCache();
					return null;
				}
				return null;
			};
			Object provider = Proxy.newProxyInstance(spiClass.getClassLoader(), new Class<?>[]{providerClass}, handler);
			Method register = spiClass.getMethod("register", providerClass);
			register.invoke(null, provider);

			initialized = true;
			YoukaisHomecoming.LOGGER.info("Registered Youkai Homecoming client preview provider with Dynamic Stage");
		} catch (Throwable t) {
			YoukaisHomecoming.LOGGER.warn("Could not register Dynamic Stage client preview: {}", t.toString());
		}
	}

	@SuppressWarnings("unchecked")
	private static void renderFrame(PoseStack poseStack, Camera camera, float partialTick, Object frame) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			clearCache();
			return;
		}
		if (cachedLevel.get() != mc.level) {
			clearCache();
			cachedLevel = new WeakReference<>(mc.level);
		}
		try {
			int displayTick = (int) frameDisplayTick.invoke(frame);
			String selectedEventId = String.valueOf(frameSelectedEventId.invoke(frame));
			List<Object> cues = (List<Object>) frameCues.invoke(frame);
			if (cues == null || cues.isEmpty()) {
				return;
			}

			long deadline = System.nanoTime() + FRAME_SIM_BUDGET_NANOS;
			Vec3 camPos = camera.getPosition();

			// Pass 1: Draw pre-baked 3D Shooter trajectory polylines
			poseStack.pushPose();
			poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			RenderSystem.depthMask(false);
			RenderSystem.setShader(GameRenderer::getPositionColorShader);
			Matrix4f matrix = poseStack.last().pose();

			List<CachedWave> activeToRender = new ArrayList<>();
			for (Object cue : cues) {
				String cueId = String.valueOf(cueCueId.invoke(cue));
				if (!"yh:wave_spell".equals(cueId) && !"youkaishomecoming:wave_spell".equals(cueId)) {
					continue;
				}
				String eventId = String.valueOf(cueEventId.invoke(cue));
				int atTick = (int) cueAtTick.invoke(cue);
				Vec3 worldPos = (Vec3) cueWorldPos.invoke(cue);
				float yaw = (float) cueYaw.invoke(cue);
				float pitch = (float) cuePitch.invoke(cue);
				String payloadRaw = String.valueOf(cuePayloadJson.invoke(cue));

				ParsedWave parsed = parseWavePayload(payloadRaw);
				if (parsed == null) continue;
				SpellDefinition def = SpellRegistry.get(parsed.spellId);
				if (def == null) continue;

				boolean selected = eventId.equals(selectedEventId);
				int localTick = displayTick - atTick;
				boolean inWindow = localTick >= 0 && localTick <= Math.min(MAX_PREVIEW_WINDOW_TICKS, parsed.duration + 180);
				if (!selected && !inWindow) {
					continue;
				}

				CachedWave wave = getOrCreateWave(eventId, def, worldPos, yaw, pitch, parsed.duration);
				wave.ensureTrajectoriesBaked(deadline);
				drawTrajectories(matrix, wave.trajectories, selected, inWindow);

				if (inWindow) {
					wave.stepToward(localTick, deadline);
					activeToRender.add(wave);
				}
			}

			RenderSystem.depthMask(true);
			RenderSystem.disableBlend();
			poseStack.popPose();

			// Pass 2: Render live simulated Shooters, Danmaku, and Lasers in world space
			if (!activeToRender.isEmpty()) {
				renderSimulatedEntities(poseStack, camera, partialTick, activeToRender);
			}
		} catch (Throwable ignored) {
		}
	}

	private static void renderSimulatedEntities(PoseStack poseStack, Camera camera, float partialTick,
												List<CachedWave> waves) {
		Minecraft mc = Minecraft.getInstance();
		EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
		MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
		Vec3 camPos = camera.getPosition();

		ProjectileRenderHelper.cameraOrientationOverride = null;
		boolean prevShadow = true;
		dispatcher.setRenderShadow(false);
		poseStack.pushPose();
		poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
		try {
			for (CachedWave wave : waves) {
				List<Entity> entities = wave.scene.getHolder().getLocalEntities();
				for (int i = 0, size = entities.size(); i < size; i++) {
					Entity entity = entities.get(i);
					if (entity == null || entity.isRemoved()) continue;
					try {
						dispatcher.render(entity, entity.getX(), entity.getY(), entity.getZ(),
								entity.getYRot(), partialTick, poseStack, buffer, LightTexture.FULL_BRIGHT);
					} catch (RuntimeException ignored) {
					}
				}
			}
			ProjectileRenderHelper.flushPreviewQueue(buffer);
			buffer.endBatch();
		} finally {
			poseStack.popPose();
			dispatcher.setRenderShadow(prevShadow);
		}
	}

	private static void drawTrajectories(Matrix4f matrix, List<List<Vec3>> trajectories,
										 boolean selected, boolean activeWindow) {
		if (trajectories.isEmpty()) return;
		float r = selected ? 0.35F : 0.18F;
		float g = selected ? 1.0F : 0.90F;
		float b = 1.0F;
		float alpha = selected ? 0.95F : (activeWindow ? 0.68F : 0.30F);

		BufferBuilder builder = Tesselator.getInstance().getBuilder();
		builder.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
		boolean any = false;
		for (List<Vec3> path : trajectories) {
			if (path.size() < 2) continue;
			for (int i = 0; i < path.size() - 1; i++) {
				Vec3 a = path.get(i);
				Vec3 bPos = path.get(i + 1);
				builder.vertex(matrix, (float) a.x, (float) a.y, (float) a.z).color(r, g, b, alpha).endVertex();
				builder.vertex(matrix, (float) bPos.x, (float) bPos.y, (float) bPos.z).color(r, g, b, alpha).endVertex();
				any = true;
			}
		}
		if (any) {
			BufferUploader.drawWithShader(builder.end());
		} else {
			builder.end().release();
		}
	}

	private static CachedWave getOrCreateWave(String eventId, SpellDefinition def, Vec3 worldPos,
											  float yaw, float pitch, int duration) {
		SceneKey key = new SceneKey(eventId, def.id,
				Math.round(worldPos.x * 10.0D), Math.round(worldPos.y * 10.0D), Math.round(worldPos.z * 10.0D),
				Math.round(yaw * 2.0F), Math.round(pitch * 2.0F), duration);
		CachedWave existing = CACHE.get(key);
		if (existing != null) {
			return existing;
		}
		while (CACHE.size() >= MAX_CACHED_SCENES) {
			var it = CACHE.entrySet().iterator();
			if (!it.hasNext()) break;
			CachedWave oldest = it.next().getValue();
			it.remove();
			oldest.dispose();
		}
		CachedWave created = new CachedWave(key, def, worldPos, yaw, pitch, duration);
		CACHE.put(key, created);
		return created;
	}

	public static void clearCache() {
		for (CachedWave wave : CACHE.values()) {
			wave.dispose();
		}
		CACHE.clear();
	}

	@Nullable
	private static ParsedWave parseWavePayload(String raw) {
		if (raw == null || raw.isBlank()) return null;
		try {
			JsonObject json = JsonParser.parseString(raw).getAsJsonObject();
			if (!json.has("spell")) return null;
			ResourceLocation id = ResourceLocation.tryParse(json.get("spell").getAsString().trim());
			if (id == null) return null;
			int dur = json.has("duration") ? Math.max(1, Math.min(300, json.get("duration").getAsInt())) : 60;
			return new ParsedWave(id, dur);
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static Vec3 lookVec(float yawDeg, float pitchDeg) {
		double y = Math.toRadians(yawDeg);
		double p = Math.toRadians(pitchDeg);
		double cosP = Math.cos(p);
		return new Vec3(-Math.sin(y) * cosP, -Math.sin(p), Math.cos(y) * cosP).normalize();
	}

	private record ParsedWave(ResourceLocation spellId, int duration) {
	}

	private record SceneKey(String eventId, ResourceLocation spellId,
							long qx, long qy, long qz, int qYaw, int qPitch, int duration) {
	}

	private static final class CachedWave {
		private final SceneKey key;
		private final Vec3 worldPos;
		private final float yaw;
		private final float pitch;
		private final int spawnerDuration;
		private final VirtualSpellScene scene;
		private int currentTick = -1;
		private boolean trajectoriesBaked;
		private final List<List<Vec3>> trajectories = new ArrayList<>();

		private CachedWave(SceneKey key, SpellDefinition def, Vec3 worldPos, float yaw, float pitch, int duration) {
			this.key = key;
			this.worldPos = worldPos;
			this.yaw = yaw;
			this.pitch = pitch;
			this.spawnerDuration = duration;
			this.scene = new VirtualSpellScene(def);
			configureHolder();
		}

		private void configureHolder() {
			PreviewCardHolder holder = scene.getHolder();
			holder.setTargetCollisionsEnabled(false);
			holder.random().setSeed(key.hashCode() * 31L + 17L);
			holder.setCasterCenter(worldPos);
			Vec3 targetPos = worldPos.add(lookVec(yaw, pitch).scale(16.0D));
			holder.setTargetCenter(targetPos);
			// Immediately zero finite-difference velocity so aim-lead actions never see a 5000-block/tick spike.
			holder.setTargetVelocity(Vec3.ZERO);
		}

		private void resetScene() {
			scene.releaseYsmPreview();
			scene.reset();
			configureHolder();
			currentTick = 0;
		}

		private void ensureTrajectoriesBaked(long deadlineNanos) {
			if (trajectoriesBaked || System.nanoTime() >= deadlineNanos) {
				return;
			}
			resetScene();
			IdentityHashMap<ShooterEntity, List<Vec3>> tracks = new IdentityHashMap<>();
			int bakeTicks = Math.min(TRAJECTORY_BAKE_TICKS, spawnerDuration + 90);
			for (int t = 0; t < bakeTicks; t++) {
				if (t < spawnerDuration) {
					scene.step();
				} else {
					scene.getHolder().tick();
				}
				List<Entity> entities = scene.getHolder().getLocalEntities();
				for (int i = 0, size = entities.size(); i < size; i++) {
					if (entities.get(i) instanceof ShooterEntity shooter) {
						List<Vec3> pts = tracks.computeIfAbsent(shooter, ignored -> new ArrayList<>());
						Vec3 p = shooter.position();
						if (pts.isEmpty() || pts.get(pts.size() - 1).distanceToSqr(p) > 0.04D) {
							pts.add(p);
						}
					}
				}
			}
			trajectories.clear();
			trajectories.addAll(tracks.values());
			trajectoriesBaked = true;
			currentTick = bakeTicks;
		}

		private void stepToward(int targetTick, long deadlineNanos) {
			int clamped = Math.max(0, Math.min(MAX_PREVIEW_WINDOW_TICKS, targetTick));
			if (currentTick < 0 || clamped < currentTick) {
				resetScene();
			}
			while (currentTick < clamped && System.nanoTime() < deadlineNanos) {
				if (currentTick < spawnerDuration) {
					scene.step();
				} else {
					scene.getHolder().tick();
				}
				currentTick++;
				// Hard safety bound so preview stays fluid
				if (scene.getHolder().getEntityCount() > 2000) {
					break;
				}
			}
		}

		private void dispose() {
			scene.releaseYsmPreview();
			scene.getHolder().clear();
		}
	}
}
