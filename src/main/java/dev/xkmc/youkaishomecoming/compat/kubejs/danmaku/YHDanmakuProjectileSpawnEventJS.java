package dev.xkmc.youkaishomecoming.compat.kubejs.danmaku;

import dev.latvian.mods.kubejs.event.EventJS;
import dev.xkmc.fastprojectileapi.render.virtual.ClientDanmakuCache;
import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;

public final class YHDanmakuProjectileSpawnEventJS extends EventJS {

	private final ClientDanmakuCache cache;
	private final SimplifiedProjectile projectile;
	private final YHDanmakuProjectileSnapshot snapshot;

	YHDanmakuProjectileSpawnEventJS(ClientDanmakuCache cache, SimplifiedProjectile projectile) {
		this.cache = cache;
		this.projectile = projectile;
		snapshot = new YHDanmakuProjectileSnapshot(projectile);
	}

	public YHDanmakuProjectileSnapshot getProjectile() { return snapshot; }

	/** Opt in to per-tick updates and a final removal event for this projectile. */
	public boolean track() { return cache.track(projectile); }
}
