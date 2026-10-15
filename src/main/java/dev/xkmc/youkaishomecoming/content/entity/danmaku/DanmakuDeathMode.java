package dev.xkmc.youkaishomecoming.content.entity.danmaku;

import java.util.Locale;

/**
 * Controls what happens to danmaku already emitted by an entity when that
 * entity dies.
 */
public enum DanmakuDeathMode {
	/** Erase the entity's active danmaku during death cleanup. */
	CLEAR,
	/** Stop generating new danmaku, but let emitted danmaku finish normally. */
	DRAIN;

	public static DanmakuDeathMode parse(String mode) {
		if (mode == null || mode.isBlank()) {
			throw new IllegalArgumentException("Danmaku death mode is required: CLEAR or DRAIN");
		}
		return valueOf(mode.toUpperCase(Locale.ROOT));
	}
}
