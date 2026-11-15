package dev.xkmc.youkaishomecoming.content.entity.danmaku;

import net.minecraft.world.entity.player.Player;

/** Marks invisible runtime hosts that must never participate in combat collision. */
public interface DanmakuHostProxy {

	default boolean isOwnedBy(Player player) {
		return false;
	}
}
