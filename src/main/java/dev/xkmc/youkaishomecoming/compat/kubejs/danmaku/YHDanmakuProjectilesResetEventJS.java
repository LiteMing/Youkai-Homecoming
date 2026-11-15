package dev.xkmc.youkaishomecoming.compat.kubejs.danmaku;

import dev.latvian.mods.kubejs.event.EventJS;

public final class YHDanmakuProjectilesResetEventJS extends EventJS {

	private final String reason;

	YHDanmakuProjectilesResetEventJS(String reason) {
		this.reason = reason;
	}

	public String getReason() { return reason; }
}
