package dev.xkmc.fastprojectileapi.render.virtual;

import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;

/** Optional client-side observer for script integrations. Callbacks run on the client thread. */
public interface ClientDanmakuLifecycleListener {

	void onSpawn(ClientDanmakuCache cache, SimplifiedProjectile projectile);

	void onUpdate(SimplifiedProjectile projectile);

	void onRemoved(SimplifiedProjectile projectile, boolean kill);

	void onReset(String reason);
}
