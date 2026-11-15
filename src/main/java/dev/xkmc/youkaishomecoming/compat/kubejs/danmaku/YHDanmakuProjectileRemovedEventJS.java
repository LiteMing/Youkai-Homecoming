package dev.xkmc.youkaishomecoming.compat.kubejs.danmaku;

public final class YHDanmakuProjectileRemovedEventJS extends YHDanmakuProjectileEventJS {

	private final boolean kill;

	YHDanmakuProjectileRemovedEventJS(YHDanmakuProjectileSnapshot projectile, boolean kill) {
		super(projectile);
		this.kill = kill;
	}

	public boolean isKill() { return kill; }
}
