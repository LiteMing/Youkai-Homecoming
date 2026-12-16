package dev.xkmc.fastprojectileapi.render.virtual;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import dev.xkmc.fastprojectileapi.entity.AsyncProjectile;
import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;
import dev.xkmc.fastprojectileapi.render.core.DanmakuRenderStates;
import dev.xkmc.fastprojectileapi.render.core.GiantDanmakuScreenOverlay;
import dev.xkmc.fastprojectileapi.render.core.ProjTypeHolder;
import dev.xkmc.fastprojectileapi.render.core.ProjectileRenderer;
import dev.xkmc.fastprojectileapi.render.type.LayeredRotatingProjectileType;
import dev.xkmc.fastprojectileapi.render.type.RotatingProjectileType;
import dev.xkmc.fastprojectileapi.render.type.SimpleProjectileType;
import dev.xkmc.l2serial.util.Wrappers;
import dev.xkmc.youkaishomecoming.compat.timeclock.VirtualDanmakuClock;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.IYHDanmaku;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemDanmakuEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemDanmakuRenderer;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.LaserHitDispositionEffect;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.YHBaseLaserEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.TextDanmakuRenderer;
import dev.xkmc.youkaishomecoming.compat.ysm.YsmProjectileRenderBridge;
import dev.xkmc.youkaishomecoming.content.item.danmaku.DanmakuItem;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.mojang.blaze3d.systems.RenderSystem;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinTask;

public class ClientDanmakuCache {

	private static final Logger LOGGER = LogUtils.getLogger();

	/** Debug hit boxes are client overlays and must remain visible through models. */
	private static final RenderType DANMAKU_HITBOX_LINES = DanmakuHitboxRenderStates.LINES;

	public static RenderType danmakuHitboxRenderType() {
		return DANMAKU_HITBOX_LINES;
	}

	/**
	 * Minimum entity count to justify parallel tick.
	 * Below this, single-threaded is faster due to thread scheduling overhead.
	 */
	private static final int PARALLEL_TICK_THRESHOLD = 2000;
	private static final int MAX_TICK_THREADS = 4;

	private static ClientDanmakuCache CACHE = null;
	@Nullable
	private static ClientDanmakuLifecycleListener LIFECYCLE_LISTENER;
	private static EntityRenderer[] RENDERERS;

	private static <T extends SimplifiedProjectile> EntityRenderer<T> getRenderer(EntityRenderDispatcher disp, T e) {
		int id = e.getTypeId();
		if (RENDERERS == null || RENDERERS.length <= id) {
			RENDERERS = new EntityRenderer[id + 1];
		}
		if (RENDERERS[id] == null) {
			RENDERERS[id] = disp.getRenderer(e);
		}
		return Wrappers.cast(RENDERERS[id]);
	}

	public static ClientDanmakuCache get(Level level) {
		if (CACHE == null || CACHE.level != level) {
			if (CACHE != null) CACHE.resetTracking("world_change");
			CACHE = new ClientDanmakuCache(level);
		}
		return CACHE;
	}

	public static void setLifecycleListener(@Nullable ClientDanmakuLifecycleListener listener) {
		LIFECYCLE_LISTENER = listener;
	}

	public static void unload(Level level) {
		if (CACHE != null && CACHE.level == level) {
			CACHE.resetTracking("world_unload");
			CACHE = null;
		}
	}

	public static void disconnect() {
		if (CACHE != null) {
			CACHE.resetTracking("disconnect");
			CACHE = null;
		}
	}

	public static void clearCurrentTracking() {
		if (CACHE == null) {
			if (LIFECYCLE_LISTENER != null) LIFECYCLE_LISTENER.onReset("script");
			return;
		}
		CACHE.resetTracking("script");
	}

	private final Level level;
	private float lastGlobalPartialTick;
	private final LinkedList<SimplifiedProjectile> all = new LinkedList<>();
	private final Int2ObjectOpenHashMap<SimplifiedProjectile> map = new Int2ObjectOpenHashMap<>(2048);
	private final Int2ObjectOpenHashMap<SimplifiedProjectile> tracked = new Int2ObjectOpenHashMap<>();
	/**
	 * IDs erased before their spawn packet was processed.  Network packets are
	 * normally ordered, but spawn and batched erase requests can be produced by
	 * different tick paths; keeping a short tombstone makes discard authoritative
	 * even when the client observes them in the opposite order.
	 */
	private final Int2LongOpenHashMap erasedIds = new Int2LongOpenHashMap();
	private final Int2ObjectOpenHashMap<PendingLaserProjection> pendingLaserProjections = new Int2ObjectOpenHashMap<>();
	private static final long ERASE_TOMBSTONE_TICKS = 200L;
	private static final long LASER_PROJECTION_TICKS = 200L;


	public ClientDanmakuCache(Level level) {
		this.level = level;
	}

	public void add(SimplifiedProjectile sp) {
		long now = level.getGameTime();
		long expires = erasedIds.getOrDefault(sp.getId(), Long.MIN_VALUE);
		if (expires != Long.MIN_VALUE) {
			if (expires >= now) {
				sp.markErased(false);
				return;
			}
			erasedIds.remove(sp.getId());
		}
		// Duplicate spawn packets must not create a second local projectile with
		// the same server ID.  Motion corrections use a dedicated packet instead.
		if (map.containsKey(sp.getId())) return;
		all.add(sp);
		map.put(sp.getId(), sp);
		PendingLaserProjection projection = pendingLaserProjections.remove(sp.getId());
		if (projection != null && projection.expiresAt >= now && sp instanceof YHBaseLaserEntity laser) {
			laser.applyServerHitProjection(projection.disposition, projection.wallDistance);
		}
		if (LIFECYCLE_LISTENER != null) LIFECYCLE_LISTENER.onSpawn(this, sp);
	}

	public boolean track(SimplifiedProjectile projectile) {
		if (projectile == null || !projectile.isValid() || map.get(projectile.getId()) != projectile) return false;
		tracked.put(projectile.getId(), projectile);
		return true;
	}

	public boolean track(int id) {
		return track(map.get(id));
	}

	public void untrack(int id) {
		tracked.remove(id);
	}

	private void resetTracking(String reason) {
		tracked.clear();
		if (LIFECYCLE_LISTENER != null) LIFECYCLE_LISTENER.onReset(reason);
	}

	/**
	 * Snapshot of virtual client danmaku (not in world entity list).
	 * Used by player auto-dodge pilot threat scan.
	 */
	public List<SimplifiedProjectile> snapshot() {
		if (all.isEmpty()) return List.of();
		return new ArrayList<>(all);
	}

	public SimplifiedProjectile get(int id) {
		return map.get(id);
	}

	public int size() {
		return all.size();
	}

	public void erase(int id, boolean kill) {
		erasedIds.put(id, level.getGameTime() + ERASE_TOMBSTONE_TICKS);
		pendingLaserProjections.remove(id);
		var e = map.get(id);
		if (e != null) {
			var finalSnapshot = tracked.get(id) == e ? e : null;
			e.markErased(kill);
			// Erase packets are authoritative. Remove the entry before the next
			// render pass so a discarded laser cannot leave a one-frame afterimage.
			map.remove(id);
			all.remove(e);
			if (finalSnapshot != null) notifyRemoved(finalSnapshot, kill);
		}
	}

	private void notifyRemoved(SimplifiedProjectile projectile, boolean kill) {
		if (tracked.get(projectile.getId()) != projectile) return;
		tracked.remove(projectile.getId());
		if (LIFECYCLE_LISTENER != null) LIFECYCLE_LISTENER.onRemoved(projectile, kill);
	}

	private void notifyUpdated() {
		if (LIFECYCLE_LISTENER == null || tracked.isEmpty()) return;
		for (SimplifiedProjectile projectile : new ArrayList<>(tracked.values())) {
			if (tracked.get(projectile.getId()) == projectile && map.get(projectile.getId()) == projectile
					&& projectile.isValid()) {
				LIFECYCLE_LISTENER.onUpdate(projectile);
			}
		}
	}

	public void applyLaserHitProjection(int id, LaserHitDispositionEffect disposition,
			double wallDistance) {
		var e = map.get(id);
		if (e instanceof YHBaseLaserEntity laser) {
			laser.applyServerHitProjection(disposition, wallDistance);
			return;
		}
		pendingLaserProjections.put(id, new PendingLaserProjection(disposition, wallDistance,
				level.getGameTime() + LASER_PROJECTION_TICKS));
	}

	public void tick() {
		if (!erasedIds.isEmpty()) {
			long now = level.getGameTime();
			erasedIds.int2LongEntrySet().removeIf(entry -> entry.getLongValue() < now);
		}
		if (!pendingLaserProjections.isEmpty()) {
			long now = level.getGameTime();
			pendingLaserProjections.int2ObjectEntrySet().removeIf(entry -> entry.getValue().expiresAt < now);
		}
		int size = all.size();
		if (size == 0) return;
		var clock = VirtualDanmakuClock.capture(level);
		if (clock.advancesGlobalTick()) lastGlobalPartialTick = 0;

		if (size < PARALLEL_TICK_THRESHOLD) {
			// Single-threaded path: original behavior
			List<SimplifiedProjectile> removed = null;
			var itr = all.iterator();
			while (itr.hasNext()) {
				var e = itr.next();
				if (!clock.advance(e)) continue;
				e.snapVirtualInterpolation();
				++e.tickCount;
				e.tick();
				if (!e.isValid()) {
					itr.remove();
					map.remove(e.getId());
					if (tracked.get(e.getId()) == e) {
						if (removed == null) removed = new ArrayList<>();
						removed.add(e);
					}
				}
			}
			if (removed != null) for (var e : removed) notifyRemoved(e, false);
			notifyUpdated();
			return;
		}

		// PE-1: Parallel tick for virtualized client danmaku.
		// These entities are NOT in the world (isAddedToWorld() == false),
		// so their tick() is purely self-contained:
		//   - No level.clip() interaction (onHit is no-op on client)
		//   - No entity collision (ServerLevel check skips it)
		//   - setPosRaw directly assigns position (no world index update)
		//   - Each entity's mover is its own instance (no cross-entity state)
		// Therefore the entire tick() can safely run in parallel.

		// Snapshot to ArrayList for indexed parallel access
		List<SimplifiedProjectile> snapshot = new ArrayList<>(all);
		boolean[] advancing = new boolean[size];
		for (int i = 0; i < size; i++) {
			var projectile = snapshot.get(i);
			advancing[i] = clock.advance(projectile);
			if (advancing[i] && projectile instanceof AsyncProjectile async) {
				async.prepareParallelTick(async.tickCount + 1);
			}
		}

		// Parallel: full tick for each entity. If one chunk fails, finish joining
		// every worker before resuming only the entities no worker had started.
		int threads = Math.min(MAX_TICK_THREADS, Runtime.getRuntime().availableProcessors());
		if (threads <= 1) threads = 2;
		int chunkSize = (size + threads - 1) / threads;
		ForkJoinTask<?>[] tasks = new ForkJoinTask<?>[threads];
		boolean[] attempted = new boolean[size];
		Throwable failure = null;
		try {
			for (int t = 0; t < threads; t++) {
				int from = t * chunkSize;
				int to = Math.min(from + chunkSize, size);
				if (from >= to) continue;
				tasks[t] = ForkJoinPool.commonPool().submit(() -> {
					for (int i = from; i < to; i++) {
						attempted[i] = true;
						var e = snapshot.get(i);
						if (!advancing[i]) continue;
						e.snapVirtualInterpolation();
						++e.tickCount;
						if (e instanceof AsyncProjectile async) async.tickAfterParallelPreparation();
						else e.tick();
					}
				});
			}
		} catch (Throwable ex) {
			failure = ex;
		}
		for (var task : tasks) {
			if (task == null) continue;
			try {
				task.join();
			} catch (Throwable ex) {
				if (failure == null) failure = ex;
				else if (failure != ex) failure.addSuppressed(ex);
			}
		}
		if (failure instanceof Error error) throw error;
		if (failure != null) {
			LOGGER.warn("Parallel client tick failed, resuming unstarted entities sequentially", failure);
			for (int i = 0; i < size; i++) {
				if (attempted[i]) continue;
				var e = snapshot.get(i);
				if (!advancing[i]) continue;
				e.snapVirtualInterpolation();
				++e.tickCount;
				if (e instanceof AsyncProjectile async) async.tickAfterParallelPreparation();
				else e.tick();
			}
		}

		// Remove invalid entities only after every parallel tick has joined.
		List<SimplifiedProjectile> removed = null;
		var itr = all.iterator();
		while (itr.hasNext()) {
			var e = itr.next();
			if (!e.isValid()) {
				itr.remove();
				map.remove(e.getId());
				if (tracked.get(e.getId()) == e) {
					if (removed == null) removed = new ArrayList<>();
					removed.add(e);
				}
			}
		}
		if (removed != null) for (var e : removed) notifyRemoved(e, false);
		notifyUpdated();
	}

	private record PendingLaserProjection(LaserHitDispositionEffect disposition,
			double wallDistance, long expiresAt) {
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public void renderAll(Camera cam, Frustum frustum, PoseStack pose, float pTick, MultiBufferSource.BufferSource buffer) {
		YsmProjectileRenderBridge.beginFrame(Minecraft.getInstance().level);
		Vec3 vec3 = cam.getPosition();
		double camx = vec3.x();
		double camy = vec3.y();
		double camz = vec3.z();
		EntityRenderDispatcher disp = Minecraft.getInstance().getEntityRenderDispatcher();

		// PE-2: Extract view matrix once for billboard fast path (same idea as PB3 for preview).
		// For billboard types, bypass PoseStack push/translate/scale/pop entirely.
		// Oculus-compatible: vertices ultimately flow through BulkDataWriter.bulkWrite which
		// uses vanilla's putBulkData(ByteBuffer) — Embeddium does not intercept that overload.
		// Skipping EntityRenderDispatcher.render also bypasses Iris's setCurrentEntity context,
		// which is harmless because POSITION_TEX_COLOR shader does not read iris_Entity.
		Matrix4f viewMat = pose.last().pose();
		float viewScale = (float) Math.cbrt(Math.abs(viewMat.determinant3x3()));

		// Cache danmaku renderer (all ItemDanmakuEntity share the same EntityType → same renderer)
		ItemDanmakuRenderer<?> cachedRenderer = null;
		Map<String, Integer> ysmInstances = new HashMap<>();
		float rawPartialTick = Minecraft.getInstance().isPaused() ? pTick : Minecraft.getInstance().getFrameTime();
		var clock = VirtualDanmakuClock.capture(level);
		float normalPartialTick = clock.normalPartialTick(pTick, rawPartialTick);
		float globalPartialTick = globalPartialTick(clock, rawPartialTick);

		for (var e : all) {
			if (!e.isValid()) continue;
			float partialTick = renderPartialTick(e, normalPartialTick, rawPartialTick, globalPartialTick);
			// Billboard fast path for ItemDanmakuEntity
			if (e instanceof ItemDanmakuEntity danmaku) {
				DanmakuItem item = danmaku.getItem().getItem() instanceof DanmakuItem di ? di : null;
				if (item != null) {
					acceptGiantOverlay(danmaku, item, partialTick, camx, camy, camz);
				}
				if (cachedRenderer == null) {
					var r = getRenderer(disp, e);
					if (r instanceof ItemDanmakuRenderer<?> dr) cachedRenderer = dr;
				}
				if (cachedRenderer != null) {
					if (!((EntityRenderer) cachedRenderer).shouldRender(danmaku, frustum, camx, camy, camz)) continue;
					if (item == null) continue;

					var typeHolder = item.getTypeForRender(danmaku.getItem());
					var type = typeHolder.getType();

					// Camera-relative world position + render offset (bbHeight/2)
					float wx = (float) (Mth.lerp(partialTick, danmaku.xOld, danmaku.getX()) - camx);
					float wy = (float) (Mth.lerp(partialTick, danmaku.yOld, danmaku.getY()) - camy + danmaku.getBbHeight() / 2.0);
					float wz = (float) (Mth.lerp(partialTick, danmaku.zOld, danmaku.getZ()) - camz);
					int renderColor = cachedRenderer.color(danmaku, partialTick);
					if (danmaku.hasYsmProjectile()) {
						String key = danmaku.ysmProjectileModel()
								+ "|" + danmaku.ysmProjectileMaxInstances();
						int ordinal = ysmInstances.getOrDefault(key, 0);
						ysmInstances.put(key, ordinal + 1);
						int ysmTint = DanmakuRenderStates.fading(item.type.display(), renderColor, cachedRenderer, danmaku);
						if (YsmProjectileRenderBridge.render(danmaku, pose, buffer, LightTexture.FULL_BRIGHT,
								partialTick, wx, wy, wz, ordinal, ysmTint)) continue;
					}

					if (type instanceof SimpleProjectileType st) {
						float vx = viewMat.m00() * wx + viewMat.m10() * wy + viewMat.m20() * wz + viewMat.m30();
						float vy = viewMat.m01() * wx + viewMat.m11() * wy + viewMat.m21() * wz + viewMat.m31();
						float vz = viewMat.m02() * wx + viewMat.m12() * wy + viewMat.m22() * wz + viewMat.m32();
						float scale = viewScale * danmaku.scale();
						int col = DanmakuRenderStates.fading(st.display(), renderColor, cachedRenderer, danmaku);
						((ProjTypeHolder) typeHolder).accept(new SimpleProjectileType.Ins(vx, vy, vz, scale, col));
						continue;
					} else if (type instanceof LayeredRotatingProjectileType lt) {
						float vx = viewMat.m00() * wx + viewMat.m10() * wy + viewMat.m20() * wz + viewMat.m30();
						float vy = viewMat.m01() * wx + viewMat.m11() * wy + viewMat.m21() * wz + viewMat.m31();
						float vz = viewMat.m02() * wx + viewMat.m12() * wy + viewMat.m22() * wz + viewMat.m32();
						float scale = viewScale * danmaku.scale();
						float zAngle = (float) Math.toRadians((danmaku.tickCount + partialTick) * 360f / (float) lt.rot());
						int tint = DanmakuRenderStates.fading(lt.display(), renderColor, cachedRenderer, danmaku);
						int white = (tint & 0xff000000) | 0xffffff;
						((ProjTypeHolder) typeHolder).accept(new LayeredRotatingProjectileType.Ins(
								vx, vy, vz, scale, zAngle, tint, white));
						continue;
					} else if (type instanceof RotatingProjectileType rt) {
						float vx = viewMat.m00() * wx + viewMat.m10() * wy + viewMat.m20() * wz + viewMat.m30();
						float vy = viewMat.m01() * wx + viewMat.m11() * wy + viewMat.m21() * wz + viewMat.m31();
						float vz = viewMat.m02() * wx + viewMat.m12() * wy + viewMat.m22() * wz + viewMat.m32();
						float scale = viewScale * danmaku.scale();
						float zAngle = (float) Math.toRadians((danmaku.tickCount + partialTick) * 360f / (float) rt.rot());
						int col = DanmakuRenderStates.fading(rt.display(), renderColor, cachedRenderer, danmaku);
						((ProjTypeHolder) typeHolder).accept(new RotatingProjectileType.Ins(vx, vy, vz, scale, zAngle, col));
						continue;
					}
					// Non-billboard types: fall through to standard path
				}
			}

			// Standard path: PoseStack-based rendering for non-billboard types and non-danmaku entities
			this.maybeRenderEntity(disp, frustum, e, camx, camy, camz, partialTick, pose, buffer, false);
		}
		YsmProjectileRenderBridge.endFrame();
	}

	private float globalPartialTick(VirtualDanmakuClock clock, float rawPartialTick) {
		// Rate changes and TimeClock sync can rebase the fractional clock mid-segment.
		lastGlobalPartialTick = Math.max(lastGlobalPartialTick, clock.globalPartialTick(rawPartialTick));
		return lastGlobalPartialTick;
	}

	private static float renderPartialTick(SimplifiedProjectile e, float normal, float raw, float global) {
		return switch (e.virtualClockMode()) {
			case VirtualDanmakuClock.FROZEN -> 0;
			case VirtualDanmakuClock.GLOBAL_SLOW -> global;
			case VirtualDanmakuClock.ENTITY_SLOW -> VirtualDanmakuClock.entityPartialTick(e, raw);
			default -> normal;
		};
	}

	/** Render debug hit boxes after the complete world pass, above all entity models. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public void renderHitboxes(Camera cam, Frustum frustum, PoseStack pose, float pTick) {
		Minecraft minecraft = Minecraft.getInstance();
		EntityRenderDispatcher disp = minecraft.getEntityRenderDispatcher();
		if (!disp.shouldRenderHitBoxes() || minecraft.showOnlyReducedInfo()) return;
		Vec3 camera = cam.getPosition();
		double camx = camera.x();
		double camy = camera.y();
		double camz = camera.z();
		var lineBuffers = MultiBufferSource.immediate(new BufferBuilder(DANMAKU_HITBOX_LINES.bufferSize()));
		VertexConsumer lines = lineBuffers.getBuffer(DANMAKU_HITBOX_LINES);
		float rawPartialTick = minecraft.isPaused() ? pTick : minecraft.getFrameTime();
		var clock = VirtualDanmakuClock.capture(level);
		float normalPartialTick = clock.normalPartialTick(pTick, rawPartialTick);
		float globalPartialTick = globalPartialTick(clock, rawPartialTick);
		for (var e : all) {
			EntityRenderer renderer = getRenderer(disp, e);
			if (!renderer.shouldRender(e, frustum, camx, camy, camz)) continue;
			float partialTick = renderPartialTick(e, normalPartialTick, rawPartialTick, globalPartialTick);
			double x = Mth.lerp(partialTick, e.xOld, e.getX()) - camx;
			double y = Mth.lerp(partialTick, e.yOld, e.getY()) - camy;
			double z = Mth.lerp(partialTick, e.zOld, e.getZ()) - camz;
			pose.pushPose();
			pose.translate(x, y, z);
			renderHitbox(pose, lines, e, partialTick);
			pose.popPose();
		}
		// Detached camera mods can use a non-player camera entity; render the real player's box.
		Player player = cam.getEntity() instanceof Player cameraPlayer ? cameraPlayer : minecraft.player;
		if (player != null && !all.isEmpty() && cam.isDetached()) {
			renderPlayerHitbox(pose, lines, player, camx, camy, camz, pTick);
		}
		endHitboxBatch(lineBuffers);
	}

	/**
	 * Submit the overlay with depth disabled. The render type also carries this
	 * state, but setting it around the immediate batch keeps the overlay visible
	 * when a level renderer or shader mod leaves a stale depth state behind.
	 */
	public static void endHitboxBatch(MultiBufferSource.BufferSource buffers) {
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		try {
			buffers.endBatch(DANMAKU_HITBOX_LINES);
		} finally {
			RenderSystem.depthMask(true);
			RenderSystem.enableDepthTest();
		}
	}

	private static void acceptGiantOverlay(ItemDanmakuEntity danmaku, DanmakuItem item, float pTick,
										 double camx, double camy, double camz) {
		if (!item.isGiant()) return;
		double x = Mth.lerp(pTick, danmaku.xOld, danmaku.getX());
		double y = Mth.lerp(pTick, danmaku.yOld, danmaku.getY()) + danmaku.getBbHeight() / 2.0;
		double z = Mth.lerp(pTick, danmaku.zOld, danmaku.getZ());
		double radius = Math.max(0.0001, danmaku.scale() * 0.5);
		double dx = camx - x;
		double dy = camy - y;
		double dz = camz - z;
		float insideScore = (float) ((radius - Math.sqrt(dx * dx + dy * dy + dz * dz)) / radius);
		GiantDanmakuScreenOverlay.accept(item.giantOverlayTexture(), danmaku.getRenderTint(pTick), insideScore);
	}

	private <E extends SimplifiedProjectile> void maybeRenderEntity(
			EntityRenderDispatcher disp, Frustum frustum, E e,
			double camx, double camy, double camz, float pTick,
			PoseStack pose, MultiBufferSource.BufferSource buffer, boolean renderHitBoxes
	) {
		EntityRenderer<E> er = getRenderer(disp, e);
		if (!er.shouldRender(e, frustum, camx, camy, camz)) return;
		double dx = Mth.lerp(pTick, e.xOld, e.getX());
		double dy = Mth.lerp(pTick, e.yOld, e.getY());
		double dz = Mth.lerp(pTick, e.zOld, e.getZ());
		this.renderEntity(e, er, dx - camx, dy - camy, dz - camz, pTick, pose, buffer, renderHitBoxes);
	}

	public <E extends SimplifiedProjectile> void renderEntity(
			E e, EntityRenderer<E> er,
			double x, double y, double z, float pTick,
			PoseStack pose, MultiBufferSource.BufferSource buffer, boolean renderHitBoxes
	) {
		if (!(er instanceof ProjectileRenderer<?> pr)) return;
		ProjectileRenderer<E> r = Wrappers.cast(pr);
		Vec3 vec3 = er.getRenderOffset(e, pTick);
		double dx = x + vec3.x();
		double dy = y + vec3.y();
		double dz = z + vec3.z();
		pose.pushPose();
		pose.translate(dx, dy, dz);
		if (er instanceof TextDanmakuRenderer<?>) {
			er.render(e, e.getYRot(), pTick, pose, buffer, LightTexture.FULL_BRIGHT);
		} else {
			r.render(e, pTick, pose);
		}
		if (renderHitBoxes) {
			pose.translate(-vec3.x(), -vec3.y(), -vec3.z());
			var lineBuffers = MultiBufferSource.immediate(new BufferBuilder(DANMAKU_HITBOX_LINES.bufferSize()));
			renderHitbox(pose, lineBuffers.getBuffer(DANMAKU_HITBOX_LINES), e, pTick);
			lineBuffers.endBatch(DANMAKU_HITBOX_LINES);
		}
		pose.popPose();
	}

	public static void renderHitbox(PoseStack pose, VertexConsumer vc, Entity e, float pTick) {
		AABB aabb = e.getBoundingBox().move(-e.getX(), -e.getY(), -e.getZ());
		LevelRenderer.renderLineBox(pose, vc, aabb, 1.0F, 1.0F, 1.0F, 1.0F);
		Vec3 vec3 = e.getViewVector(pTick);
		Matrix4f mat4 = pose.last().pose();
		Matrix3f mat3 = pose.last().normal();
		vc.vertex(mat4, 0.0F, e.getEyeHeight(), 0.0F)
				.color(0, 0, 255, 255)
				.normal(mat3, (float) vec3.x, (float) vec3.y, (float) vec3.z)
				.endVertex();
		vc.vertex(mat4,
						(float) (vec3.x * 2.0D),
						(float) (e.getEyeHeight() + vec3.y * 2.0D),
						(float) (vec3.z * 2.0D)
				).color(0, 0, 255, 255)
				.normal(mat3, (float) vec3.x, (float) vec3.y, (float) vec3.z)
				.endVertex();
	}

	public static void renderPlayerHitbox(PoseStack pose, VertexConsumer vc, Player e, double camx, double camy, double camz, float pTick) {
		double dx = Mth.lerp(pTick, e.xOld, e.getX()) - camx - e.getX();
		double dy = Mth.lerp(pTick, e.yOld, e.getY()) - camy - e.getY();
		double dz = Mth.lerp(pTick, e.zOld, e.getZ()) - camz - e.getZ();
		if (e.isInvisible()) {
			AABB base = e.getBoundingBox().move(dx, dy, dz);
			AABB hit = IYHDanmaku.alterEntityHitBox(e, 0, 0).move(dx, dy, dz);
			LevelRenderer.renderLineBox(pose, vc, base, 1, 1, 1, 1);
			if (!base.equals(hit)) {
				LevelRenderer.renderLineBox(pose, vc, hit, 1, 0.25f, 0.25f, 1);
			}
		}
		AABB graze = IYHDanmaku.alterEntityHitBox(e, 0, IYHDanmaku.GRAZE_RANGE).move(dx, dy, dz);
		LevelRenderer.renderLineBox(pose, vc, graze, 0.25F, 1, 0, 1);
	}

	public static void renderPlayerDanmakuHitbox(PoseStack pose, VertexConsumer vc, Player e,
			double camx, double camy, double camz, float pTick) {
		double dx = Mth.lerp(pTick, e.xOld, e.getX()) - camx - e.getX();
		double dy = Mth.lerp(pTick, e.yOld, e.getY()) - camy - e.getY();
		double dz = Mth.lerp(pTick, e.zOld, e.getZ()) - camz - e.getZ();
		AABB hit = IYHDanmaku.alterEntityHitBox(e, 0, 0).move(dx, dy, dz);
		LevelRenderer.renderLineBox(pose, vc, hit, 1, 0.25F, 0.25F, 1);
	}

}
