package dev.xkmc.youkaishomecoming.compat.kubejs.danmaku;

import dev.latvian.mods.kubejs.event.EventJS;

public class YHDanmakuProjectileEventJS extends EventJS {

	private final YHDanmakuProjectileSnapshot projectile;

	YHDanmakuProjectileEventJS(YHDanmakuProjectileSnapshot projectile) {
		this.projectile = projectile;
	}

	public YHDanmakuProjectileSnapshot getProjectile() { return projectile; }
}
