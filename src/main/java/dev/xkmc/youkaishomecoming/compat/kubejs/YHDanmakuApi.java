package dev.xkmc.youkaishomecoming.compat.kubejs;

import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuDeathMode;
import dev.xkmc.youkaishomecoming.content.entity.danmaku.DanmakuDeathModeHolder;
import net.minecraft.world.entity.Entity;

import java.util.Objects;

/** KubeJS-facing API for the lifetime of danmaku emitted by an entity. */
public final class YHDanmakuApi {

	private YHDanmakuApi() {
	}

	public static String getDeathMode(Entity entity) {
		return holder(entity).getDanmakuDeathMode().name();
	}

	public static void setDeathMode(Entity entity, String mode) {
		holder(entity).setDanmakuDeathMode(DanmakuDeathMode.parse(mode));
	}

	public static void setDeathMode(Entity entity, DanmakuDeathMode mode) {
		holder(entity).setDanmakuDeathMode(Objects.requireNonNull(mode, "mode"));
	}

	private static DanmakuDeathModeHolder holder(Entity entity) {
		Objects.requireNonNull(entity, "entity");
		if (!(entity instanceof DanmakuDeathModeHolder holder)) {
			throw new IllegalArgumentException("Entity does not support danmaku death mode: " + entity.getType());
		}
		return holder;
	}
}
