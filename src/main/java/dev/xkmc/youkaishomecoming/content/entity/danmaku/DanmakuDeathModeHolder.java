package dev.xkmc.youkaishomecoming.content.entity.danmaku;

/** Entity-level, server-side policy for danmaku emitted before death. */
public interface DanmakuDeathModeHolder {

	DanmakuDeathMode getDanmakuDeathMode();

	/** Set before death; the value is persisted with the entity. */
	void setDanmakuDeathMode(DanmakuDeathMode mode);

	default void setDanmakuDeathMode(String mode) {
		setDanmakuDeathMode(DanmakuDeathMode.parse(mode));
	}
}
