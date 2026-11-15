package dev.xkmc.youkaishomecoming.compat.kubejs.danmaku;

import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;
import dev.xkmc.fastprojectileapi.render.virtual.ClientDanmakuCache;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemDanmakuEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.ItemLaserEntity;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.TextDanmakuEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.ArrayList;
import java.util.List;

/** Client-only KubeJS access to virtual and world danmaku presentation state. */
@OnlyIn(Dist.CLIENT)
public final class YHDanmakuClient {

	private YHDanmakuClient() {
	}

	public static int getApiVersion() { return 2; }

	public static int getResourceGeneration() {
		return dev.xkmc.youkaishomecoming.init.YHClient.clientResourceGeneration();
	}

	/** Same immutable presentation snapshot for a world entity; null for unrelated entities. */
	@org.jetbrains.annotations.Nullable
	public static YHDanmakuProjectileSnapshot snapshotWorldProjectile(Entity entity) {
		return isWorldProjectile(entity) && entity.level() == Minecraft.getInstance().level
				? new YHDanmakuProjectileSnapshot((SimplifiedProjectile) entity, false) : null;
	}

	public static List<YHDanmakuProjectileSnapshot> getProjectiles() {
		var level = Minecraft.getInstance().level;
		if (level == null) return List.of();
		return ClientDanmakuCache.get(level).snapshot().stream()
				.map(YHDanmakuProjectileSnapshot::new).toList();
	}

	/** Current YH world projectile entities, for one-time script bootstrap after reload. */
	public static List<Entity> getWorldProjectiles() {
		var level = Minecraft.getInstance().level;
		if (level == null) return List.of();
		var result = new ArrayList<Entity>();
		for (var entity : level.entitiesForRendering()) {
			if (isWorldProjectile(entity) && !entity.isRemoved()) result.add(entity);
		}
		return List.copyOf(result);
	}

	static boolean isWorldProjectile(Entity entity) {
		return entity instanceof ItemDanmakuEntity
				|| entity instanceof ItemLaserEntity
				|| entity instanceof TextDanmakuEntity;
	}

	public static boolean track(int id) {
		var level = Minecraft.getInstance().level;
		return level != null && ClientDanmakuCache.get(level).track(id);
	}

	public static void untrack(int id) {
		var level = Minecraft.getInstance().level;
		if (level != null) ClientDanmakuCache.get(level).untrack(id);
	}

	/** Stops tracked updates and emits a reset event for script-owned visual state. */
	public static void clearTracking() {
		ClientDanmakuCache.clearCurrentTracking();
	}
}
