package dev.xkmc.youkaishomecoming.compat.kubejs.danmaku;

import dev.latvian.mods.kubejs.event.EventJS;
import dev.xkmc.fastprojectileapi.entity.SimplifiedProjectile;
import net.minecraft.world.entity.Entity;

public final class YHDanmakuWorldProjectileEventJS extends EventJS {

	private final Entity entity;
	private final YHDanmakuProjectileSnapshot projectile;

	YHDanmakuWorldProjectileEventJS(Entity entity, boolean includeItemStack) {
		this.entity = entity;
		projectile = new YHDanmakuProjectileSnapshot((SimplifiedProjectile) entity, includeItemStack);
	}

	public Entity getEntity() { return entity; }

	public YHDanmakuProjectileSnapshot getProjectile() {
		return projectile;
	}
}
